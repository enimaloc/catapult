package fr.enimaloc.catapult.service.notification;

import fr.enimaloc.catapult.service.category.ExtensionLayoutApplier;
import fr.enimaloc.catapult.service.binding.GameBindingLookup;
import fr.enimaloc.catapult.service.binding.RaidRestoreGateService;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatActionType;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.twitchat.TwitchatActionToken;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.account.BotToggleService;
import fr.enimaloc.catapult.service.binding.BindingService;
import fr.enimaloc.catapult.service.binding.CustomBindingActivations;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.RaidRestoreHold;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.category.CategoryApplier;
import fr.enimaloc.catapult.service.category.CategoryChain;
import fr.enimaloc.catapult.service.twitch.TwitchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TwitchatActionExecutorTest {

    @Mock private TwitchatActionTokenService actionTokenService;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private TwitchService twitchService;
    @Mock private BindingService bindingService;
    @Mock private BotToggleService botToggleService;
    @Mock private CustomBindingActivations customBindingActivations;
    private TwitchatActionExecutor executor;

    private UserAccount user;
    private UUID actionToken;

    @BeforeEach
    void setup() {
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        actionToken = UUID.randomUUID();
        lenient().when(userAccountRepository.findById(user.getId())).thenReturn(Optional.of(user));
        CategoryChain chain = new CategoryChain(customBindingActivations, mock(StreamStateService.class),
                mock(UserSettingsRepository.class), new RaidRestoreHold(), mock(GameStateService.class),
                userAccountRepository, new CategoryApplier(twitchService, mock(StreamStateService.class), org.mockito.Mockito.mock(fr.enimaloc.catapult.service.template.StreamTemplateStates.class)), mock(RaidRestoreGateService.class), mock(GameBindingLookup.class), mock(ExtensionLayoutApplier.class));
        executor = new TwitchatActionExecutor(actionTokenService, userAccountRepository, chain, bindingService,
                botToggleService, customBindingActivations);
    }

    private TwitchatActionToken tokenOf(TwitchatActionType type, Map<String, String> payload, String json) {
        TwitchatActionToken t = new TwitchatActionToken();
        t.setToken(actionToken);
        t.setUserId(user.getId());
        t.setActionType(type);
        t.setPayloadJson(json);
        lenient().when(actionTokenService.readPayload(json)).thenReturn(payload);
        return t;
    }

    @Test
    void execute_alreadyConsumedOrExpired_returnsAlreadyUsed() {
        when(actionTokenService.consume(actionToken)).thenReturn(Optional.empty());

        var result = executor.execute(actionToken);

        assertThat(result).isEqualTo(TwitchatActionExecutor.Result.ALREADY_USED_OR_EXPIRED);
        verifyNoInteractions(twitchService, bindingService, botToggleService);
    }

    @Test
    void execute_revertCategory_callsSetCategory() {
        TwitchatActionToken token = tokenOf(TwitchatActionType.REVERT_CATEGORY,
                Map.of("gameId", "111", "gameName", "Old Game"), "{}");
        when(actionTokenService.consume(actionToken)).thenReturn(Optional.of(token));

        var result = executor.execute(actionToken);

        assertThat(result).isEqualTo(TwitchatActionExecutor.Result.EXECUTED);
        verify(twitchService).setCategory(user, "111", "Old Game");
    }

    @Test
    void revert_aThrowPropagates_andKeepsTheCustomBinding() {
        TwitchatActionToken token = tokenOf(TwitchatActionType.REVERT_CATEGORY,
                Map.of("gameId", "111", "gameName", "Old Game"), "{}");
        when(actionTokenService.consume(actionToken)).thenReturn(Optional.of(token));
        doThrow(new IllegalStateException("twitch down")).when(twitchService).setCategory(user, "111", "Old Game");

        assertThatThrownBy(() -> executor.execute(actionToken))
                .isInstanceOf(IllegalStateException.class).hasMessage("twitch down");

        verify(customBindingActivations, never()).clear(any());
    }

    @Test
    void execute_bindGameCategory_callsSetTwitchGame() {
        UUID bindingId = UUID.randomUUID();
        TwitchatActionToken token = tokenOf(TwitchatActionType.BIND_GAME_CATEGORY,
                Map.of("bindingId", bindingId.toString(), "newGameId", "222", "newGameName", "New Game"), "{}");
        when(actionTokenService.consume(actionToken)).thenReturn(Optional.of(token));

        executor.execute(actionToken);

        verify(bindingService).setTwitchGame(user, bindingId, "222", "New Game");
        // Editing the game's binding is saved, not applied, while a custom binding is active: it does not end it
        verify(customBindingActivations, never()).clear(any());
    }

    @Test
    void execute_revertCategory_endsTheActiveCustomBinding() {
        TwitchatActionToken token = tokenOf(TwitchatActionType.REVERT_CATEGORY,
                Map.of("gameId", "111", "gameName", "Old Game"), "{}");
        when(actionTokenService.consume(actionToken)).thenReturn(Optional.of(token));

        executor.execute(actionToken);

        var order = inOrder(twitchService, customBindingActivations);
        order.verify(twitchService).setCategory(user, "111", "Old Game");
        order.verify(customBindingActivations).clear(user);
    }

    @Test
    void execute_revertToAppCategory_endsTheActiveCustomBinding() {
        TwitchatActionToken token = tokenOf(TwitchatActionType.REVERT_TO_APP_CATEGORY,
                Map.of("gameId", "222", "gameName", "App Game"), "{}");
        when(actionTokenService.consume(actionToken)).thenReturn(Optional.of(token));

        executor.execute(actionToken);

        var order = inOrder(twitchService, customBindingActivations);
        order.verify(twitchService).setCategory(user, "222", "App Game");
        order.verify(customBindingActivations).clear(user);
    }

    @Test
    void execute_disableBot_callsSetBotEnabledFalse() {
        TwitchatActionToken token = tokenOf(TwitchatActionType.DISABLE_BOT, Map.of(), "{}");
        when(actionTokenService.consume(actionToken)).thenReturn(Optional.of(token));

        executor.execute(actionToken);

        verify(botToggleService).setBotEnabled(user, false);
        verify(customBindingActivations, never()).clear(any());
    }

    @Test
    void execute_enableBot_callsSetBotEnabledTrue() {
        TwitchatActionToken token = tokenOf(TwitchatActionType.ENABLE_BOT, Map.of(), "{}");
        when(actionTokenService.consume(actionToken)).thenReturn(Optional.of(token));

        executor.execute(actionToken);

        verify(botToggleService).setBotEnabled(user, true);
    }

    @Test
    void execute_userNotFound_returnsUserNotFound() {
        TwitchatActionToken token = tokenOf(TwitchatActionType.DISABLE_BOT, Map.of(), "{}");
        when(actionTokenService.consume(actionToken)).thenReturn(Optional.of(token));
        when(userAccountRepository.findById(user.getId())).thenReturn(Optional.empty());

        var result = executor.execute(actionToken);

        assertThat(result).isEqualTo(TwitchatActionExecutor.Result.USER_NOT_FOUND);
        verifyNoInteractions(botToggleService);
    }
}
