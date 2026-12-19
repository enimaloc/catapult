package fr.enimaloc.catapult.chat.command.registry.catapult;

import fr.enimaloc.catapult.service.category.ExtensionLayoutApplier;
import fr.enimaloc.catapult.service.binding.GameBindingLookup;
import fr.enimaloc.catapult.service.binding.RaidRestoreGateService;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.binding.CustomBindingActivations;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
import fr.enimaloc.catapult.service.binding.RaidRestoreHold;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.category.CategoryApplier;
import fr.enimaloc.catapult.service.category.CategoryChain;
import fr.enimaloc.catapult.service.twitch.TwitchService;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CatapultSetGameFunctionTest {

    /** The real chain and applier over {@code twitchService}: the other collaborators decide nothing for a manual choice. */
    private static CategoryChain chainOver(TwitchService twitchService) {
        return new CategoryChain(mock(CustomBindingActivations.class), mock(StreamStateService.class),
            mock(UserSettingsRepository.class), new RaidRestoreHold(), mock(GameStateService.class),
            mock(UserAccountRepository.class), new CategoryApplier(twitchService, mock(StreamStateService.class), org.mockito.Mockito.mock(fr.enimaloc.catapult.service.template.StreamTemplateStates.class)), mock(RaidRestoreGateService.class), mock(GameBindingLookup.class), mock(ExtensionLayoutApplier.class));
    }

    @Test
    void nameAndParameters() {
        CatapultSetGameFunction fn = new CatapultSetGameFunction(
            mock(TwitchService.class), mock(CategoryChain.class), mock(GameStateService.class), mock(IgdbService.class),
            mock(CustomBindingActivations.class));
        assertThat(fn.namespace()).isEqualTo("catapult");
        assertThat(fn.name()).isEqualTo("setGame");
        assertThat(fn.parameterNames()).containsExactly("name", "igdbId");
        assertThat(fn.optionalParameterNames()).containsExactly("igdbId");
        assertThat(fn.isAction()).isTrue();
    }

    @Test
    void invokeWithoutAnIgdbIdResolvesTheTwitchCategoryByNameSearch() throws Exception {
        TwitchService twitchService = mock(TwitchService.class);
        GameStateService gameStateService = mock(GameStateService.class);
        IgdbService igdbService = mock(IgdbService.class);
        UserAccount user = new UserAccount();
        when(twitchService.findCategoryIdByName(user, "Cyberpunk 2077")).thenReturn(Optional.of("1877"));
        CatapultSetGameFunction fn = new CatapultSetGameFunction(twitchService, chainOver(twitchService), gameStateService, igdbService, mock(CustomBindingActivations.class));

        Object result = fn.invoke(user, new Object[]{"Cyberpunk 2077"});

        assertThat(result).isEqualTo("");
        var captor = org.mockito.ArgumentCaptor.forClass(GameBinding.class);
        verify(twitchService).updateChannelReporting(eq(user), captor.capture());
        GameBinding binding = captor.getValue();
        assertThat(binding.getUser()).isEqualTo(user);
        assertThat(binding.getSourceType()).isEqualTo(GameBinding.SourceType.MANUAL);
        assertThat(binding.getSourceName()).isEqualTo("Cyberpunk 2077");
        assertThat(binding.getTwitchGameName()).isEqualTo("Cyberpunk 2077");
        assertThat(binding.getStatus()).isEqualTo(GameBinding.Status.MANUAL);
        assertThat(binding.getCcls()).isEmpty();
        assertThat(binding.getSourceId()).isNull();
        assertThat(binding.getTwitchGameId()).isEqualTo("1877");
        verifyNoInteractions(igdbService);
        // No igdbId given — nothing to feed the in-memory cache with, no fabricated event.
        verifyNoInteractions(gameStateService);
    }

    @Test
    void invokeWithAnIgdbIdResolvesTheTwitchCategoryViaIgdbAndPinsTheInMemoryGameState() throws Exception {
        TwitchService twitchService = mock(TwitchService.class);
        GameStateService gameStateService = mock(GameStateService.class);
        IgdbService igdbService = mock(IgdbService.class);
        UserAccount user = new UserAccount();
        when(igdbService.findTwitchGameId("1877")).thenReturn(Optional.of("1877"));
        CatapultSetGameFunction fn = new CatapultSetGameFunction(twitchService, chainOver(twitchService), gameStateService, igdbService, mock(CustomBindingActivations.class));

        fn.invoke(user, new Object[]{"Cyberpunk 2077", "1877"});

        var bindingCaptor = org.mockito.ArgumentCaptor.forClass(GameBinding.class);
        verify(twitchService).updateChannelReporting(eq(user), bindingCaptor.capture());
        GameBinding binding = bindingCaptor.getValue();
        assertThat(binding.getSourceId()).isEqualTo("1877");
        assertThat(binding.getTwitchGameId()).isEqualTo("1877");
        // findCategoryIdByName never needed — the IGDB mapping alone resolved the Twitch id.
        verify(twitchService, never()).findCategoryIdByName(any(), any());

        var detectedCaptor = org.mockito.ArgumentCaptor.forClass(DetectedGame.class);
        verify(gameStateService).updateState(eq(user), detectedCaptor.capture());
        DetectedGame detected = detectedCaptor.getValue();
        assertThat(detected.getSourceId()).isEqualTo("1877");
        assertThat(detected.getSourceType()).isEqualTo(GameBinding.SourceType.MANUAL);
        assertThat(detected.getSourceName()).isEqualTo("Cyberpunk 2077");
    }

    @Test
    void invokeFallsBackToNameSearchWhenTheIgdbIdHasNoTwitchMapping() throws Exception {
        TwitchService twitchService = mock(TwitchService.class);
        GameStateService gameStateService = mock(GameStateService.class);
        IgdbService igdbService = mock(IgdbService.class);
        UserAccount user = new UserAccount();
        when(igdbService.findTwitchGameId("1877")).thenReturn(Optional.empty());
        when(twitchService.findCategoryIdByName(user, "Cyberpunk 2077")).thenReturn(Optional.of("1877"));
        CatapultSetGameFunction fn = new CatapultSetGameFunction(twitchService, chainOver(twitchService), gameStateService, igdbService, mock(CustomBindingActivations.class));

        fn.invoke(user, new Object[]{"Cyberpunk 2077", "1877"});

        var captor = org.mockito.ArgumentCaptor.forClass(GameBinding.class);
        verify(twitchService).updateChannelReporting(eq(user), captor.capture());
        assertThat(captor.getValue().getTwitchGameId()).isEqualTo("1877");
    }

    @Test
    void invokeTreatsABlankIgdbIdAsAbsent() throws Exception {
        TwitchService twitchService = mock(TwitchService.class);
        GameStateService gameStateService = mock(GameStateService.class);
        IgdbService igdbService = mock(IgdbService.class);
        UserAccount user = new UserAccount();
        when(twitchService.findCategoryIdByName(user, "Cyberpunk 2077")).thenReturn(Optional.empty());
        CatapultSetGameFunction fn = new CatapultSetGameFunction(twitchService, chainOver(twitchService), gameStateService, igdbService, mock(CustomBindingActivations.class));

        fn.invoke(user, new Object[]{"Cyberpunk 2077", ""});

        verifyNoInteractions(gameStateService);
        verifyNoInteractions(igdbService);
        var captor = org.mockito.ArgumentCaptor.forClass(GameBinding.class);
        verify(twitchService).updateChannelReporting(eq(user), captor.capture());
        assertThat(captor.getValue().getSourceId()).isNull();
        assertThat(captor.getValue().getTwitchGameId()).isNull();
    }

    @Test
    void invokeEndsTheActiveCustomBinding_afterTheCategoryIsSent() throws Exception {
        TwitchService twitchService = mock(TwitchService.class);
        CustomBindingActivations activations = mock(CustomBindingActivations.class);
        UserAccount user = new UserAccount();
        when(twitchService.findCategoryIdByName(user, "Cyberpunk 2077")).thenReturn(Optional.of("1877"));
        CatapultSetGameFunction fn = new CatapultSetGameFunction(twitchService, chainOver(twitchService), mock(GameStateService.class),
            mock(IgdbService.class), activations);

        fn.invoke(user, new Object[]{"Cyberpunk 2077"});

        var order = org.mockito.Mockito.inOrder(twitchService, activations);
        order.verify(twitchService).updateChannelReporting(eq(user), any());
        order.verify(activations).clear(user);
    }
}
