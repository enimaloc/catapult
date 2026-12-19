package fr.enimaloc.catapult.service.notification;

import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatActionType;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatDispatch;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.twitchat.TwitchatEventAction;
import fr.enimaloc.catapult.domain.twitchat.TwitchatWidgetSettings;
import fr.enimaloc.catapult.domain.stream.StreamCategorySegment;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEvent;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.ActivityLogService;
import fr.enimaloc.catapult.service.dryrun.DryRunRegistry;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import fr.enimaloc.catapult.service.template.StreamVariables;
import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.binding.GameBindingLookup;
import fr.enimaloc.catapult.service.binding.GameStateService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.BOT_DISABLED;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.BOT_ENABLED;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.CATEGORY_CHANGED_BY_CATAPULT;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.CATEGORY_CHANGED_MANUALLY;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NO_GAME_DETECTED;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.RAIDED_BY_EXTERNAL;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.RAIDED_BY_MEMBER;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.STREAM_STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TwitchatEventDispatcherTest {

    @Mock TwitchatWidgetSettingsService widgetSettingsService;
    @Mock TwitchatActionTokenService actionTokenService;
    @Mock TwitchatEventActionService eventActionService;
    @Mock ChannelEventPublisher channelEventPublisher;
    @Mock GameStateService gameStateService;
    @Mock GameBindingLookup gameBindingLookup;
    @Mock DryRunRegistry dryRunRegistry;
    @Mock ActivityLogService activityLog;
    @Mock StreamVariables streamVariables;

    TwitchatEventDispatcher dispatcher;
    UserAccount user;
    TwitchatWidgetSettings settings;

    @BeforeEach
    void setUp() {
        dispatcher = new TwitchatEventDispatcher(widgetSettingsService, actionTokenService, eventActionService,
                channelEventPublisher, gameStateService, gameBindingLookup,
                dryRunRegistry, activityLog, streamVariables);
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setTwitchUsername("streamer");
        settings = new TwitchatWidgetSettings();
        settings.setEnabled(true);
        lenient().when(widgetSettingsService.isEnabled(user)).thenAnswer(invocation -> settings.isEnabled());
        lenient().when(eventActionService.parseData(any())).thenAnswer(invocation ->
                new fr.enimaloc.catapult.common.twitchat.TwitchatPayloadValidator(
                        fr.enimaloc.catapult.common.twitchat.TwitchatCatalog.load()).parse(invocation.getArgument(0)));
        lenient().when(streamVariables.forEvent(eq(user), any())).thenAnswer(invocation ->
                stream(invocation.getArgument(1)));
    }

    /** What StreamVariables gives: the event's game when it has one, else the stream's ("Stream game"). */
    private static TemplateValues stream(String eventGame) {
        return TemplateValues.of(Map.of("GAME_NAME", eventGame == null ? "Stream game" : eventGame,
                "CATEGORY", "Cat", "TITLE", "Mon live", "ORIGINAL_TITLE", "Live", "DROP_NAME", "", "DROP_END", "",
                "GUEST_STARS", "", "@GUEST_STARS", "", "CHANNEL", "streamer", "BASE_URL", "https://catapult.test"),
                Map.of("HAS_GAME", true, "IS_MATURE", false));
    }

    private TwitchatEventAction row(String action, String json) {
        TwitchatEventAction row = new TwitchatEventAction();
        row.setAction(action);
        row.setDataJson(json);
        row.setEnabled(true);
        return row;
    }

    private TwitchatDispatch published() {
        ArgumentCaptor<TwitchatDispatch> dispatch = ArgumentCaptor.forClass(TwitchatDispatch.class);
        verify(channelEventPublisher).twitchatDispatch(eq(user.getId()), dispatch.capture());
        return dispatch.getValue();
    }

    @Test
    void categoryChangedByCatapult_rendersEveryEnabledPayload_inOrder() {
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("CUSTOM_CHAT_MESSAGE", """
                        {"message":"{{PREVIOUS_GAME_NAME}} -> {{GAME_NAME}}","actions":[
                          {"label":"Revert","url":"{{BASE_URL}}/widget/twitchat/action/{{action:REVERT_CATEGORY}}"}]}"""),
                row("EXECUTE_TRIGGER", "{\"id\":\"t-1\"}")));
        UUID token = UUID.randomUUID();
        when(actionTokenService.generate(eq(user.getId()), eq(TwitchatActionType.REVERT_CATEGORY), any())).thenReturn(token);

        dispatcher.onCategoryChangedByCatapult(user, "g2", "Celeste", "g1", "Hades");

        TwitchatDispatch dispatch = published();
        assertThat(dispatch.channel()).isEqualTo("streamer");
        assertThat(dispatch.eventType()).isEqualTo("CATEGORY_CHANGED_BY_CATAPULT");
        assertThat(dispatch.payloads()).extracting(p -> p.action()).containsExactly("CUSTOM_CHAT_MESSAGE", "EXECUTE_TRIGGER");
        Map<String, Object> chat = dispatch.payloads().getFirst().data();
        assertThat(chat.get("message")).isEqualTo("Hades -> Celeste");
        assertThat(chat.get("actions")).isEqualTo(List.of(Map.of("label", "Revert",
                "url", "https://catapult.test/widget/twitchat/action/" + token)));
    }

    private static final String BUTTON_MESSAGE =
            "{\"message\":\"{{GAME_NAME}}\",\"actions\":[{\"label\":\"Revert\",\"url\":\"{{action:REVERT_CATEGORY}}\"}]}";

    @Test
    void dryRunPrefixesTheMessage() {
        when(dryRunRegistry.isActive(user.getId())).thenReturn(true);
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("CUSTOM_CHAT_MESSAGE", "{\"message\":\"{{GAME_NAME}}\"}")));

        dispatcher.onCategoryChangedByCatapult(user, "g2", "Celeste", "g1", "Hades");

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("[dry run] Celeste");
    }

    @Test
    void dryRunRendersNoAction() {
        when(dryRunRegistry.isActive(user.getId())).thenReturn(true);
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("CUSTOM_CHAT_MESSAGE", BUTTON_MESSAGE)));

        dispatcher.onCategoryChangedByCatapult(user, "g2", "Celeste", "g1", "Hades");

        assertThat(published().payloads().getFirst().data().get("actions")).isEqualTo(List.of());
        verifyNoInteractions(actionTokenService);
    }

    @Test
    void noDryRunUnchanged() {
        when(dryRunRegistry.isActive(user.getId())).thenReturn(false);
        UUID token = UUID.randomUUID();
        when(actionTokenService.generate(eq(user.getId()), eq(TwitchatActionType.REVERT_CATEGORY), any())).thenReturn(token);
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("CUSTOM_CHAT_MESSAGE", BUTTON_MESSAGE)));

        dispatcher.onCategoryChangedByCatapult(user, "g2", "Celeste", "g1", "Hades");

        Map<String, Object> chat = published().payloads().getFirst().data();
        assertThat(chat.get("message")).isEqualTo("Celeste");
        assertThat((List<?>) chat.get("actions")).hasSize(1);
    }

    @Test
    void dryRunDropsPayloadsThatActPublicly() {
        when(dryRunRegistry.isActive(user.getId())).thenReturn(true);
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"hi\"}"),
                row("CHAT_POLL_START", "{\"title\":\"t\"}"),
                row("ANIMATED_TEXT_SET", "{\"text\":\"x\"}"),
                row("CUSTOM_CHAT_MESSAGE", "{\"message\":\"{{GAME_NAME}}\"}")));

        dispatcher.onCategoryChangedByCatapult(user, "g2", "Celeste", "g1", "Hades");

        TwitchatDispatch dispatch = published();
        assertThat(dispatch.payloads()).extracting(p -> p.action()).containsExactly("CUSTOM_CHAT_MESSAGE");
        assertThat(dispatch.payloads().getFirst().data().get("message")).isEqualTo("[dry run] Celeste");
        for (String type : List.of("SEND_MESSAGE", "CHAT_POLL_START", "ANIMATED_TEXT_SET")) {
            verify(activityLog).addEntry(user.getId(), "INFO", "[dry run] would have sent the Twitchat payload " + type);
        }
    }

    @Test
    void dryRunRemovesEveryButton() {
        when(dryRunRegistry.isActive(user.getId())).thenReturn(true);
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("CUSTOM_CHAT_MESSAGE", "{\"message\":\"x\",\"actions\":[{\"label\":\"Docs\",\"url\":\"https://example.org\"}]}")));

        dispatcher.onCategoryChangedByCatapult(user, "g2", "Celeste", "g1", "Hades");

        assertThat(published().payloads().getFirst().data().get("actions")).isEqualTo(List.of());
    }

    @Test
    void dryRunStripsAnActionPlaceholderFromTheText() {
        when(dryRunRegistry.isActive(user.getId())).thenReturn(true);
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("CUSTOM_CHAT_MESSAGE", "{\"message\":\"go {{action:REVERT_CATEGORY}}\"}")));

        dispatcher.onCategoryChangedByCatapult(user, "g2", "Celeste", "g1", "Hades");

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("[dry run] go ");
        verifyNoInteractions(actionTokenService);
    }

    @Test
    void prefixIsNotDoubled() {
        when(dryRunRegistry.isActive(user.getId())).thenReturn(true);
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("CUSTOM_CHAT_MESSAGE", "{\"message\":\"[dry run] {{GAME_NAME}}\"}")));

        dispatcher.onCategoryChangedByCatapult(user, "g2", "Celeste", "g1", "Hades");

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("[dry run] Celeste");
    }

    @Test
    void anUnreadableStoredPayload_isSkipped_andTheOthersStillGo() {
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("CUSTOM_CHAT_MESSAGE", "{not json"),
                row("EXECUTE_TRIGGER", "{\"id\":\"t-1\"}")));

        dispatcher.onCategoryChangedByCatapult(user, "g2", "Celeste", "g1", "Hades");

        assertThat(published().payloads()).extracting(p -> p.action()).containsExactly("EXECUTE_TRIGGER");
    }

    @Test
    void noPreviousCategory_dropsTheRevertButton_withoutMintingIt() {
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("CUSTOM_CHAT_MESSAGE", "{\"message\":\"x\",\"actions\":[{\"label\":\"Revert\",\"url\":\"{{action:REVERT_CATEGORY}}\"}]}")));

        dispatcher.onCategoryChangedByCatapult(user, "g2", "Celeste", null, null);

        assertThat(published().payloads().getFirst().data().get("actions")).isEqualTo(List.of());
        verify(actionTokenService, never()).generate(any(), eq(TwitchatActionType.REVERT_CATEGORY), any());
    }

    /** A chat message offering a button for each given Catapult action. */
    private TwitchatEventAction buttons(TwitchatActionType... types) {
        StringBuilder actions = new StringBuilder();
        for (TwitchatActionType type : types) {
            if (!actions.isEmpty()) actions.append(',');
            actions.append("{\"label\":\"").append(type).append("\",\"url\":\"{{action:").append(type).append("}}\"}");
        }
        return row("CUSTOM_CHAT_MESSAGE", "{\"message\":\"x\",\"actions\":[" + actions + "]}");
    }

    @SuppressWarnings("unchecked")
    private List<String> publishedButtons() {
        return ((List<Map<String, Object>>) published().payloads().getFirst().data().get("actions")).stream()
                .map(button -> (String) button.get("label")).toList();
    }

    private GameBinding bindingFor(DetectedGame detected, String appGameId) {
        GameBinding binding = new GameBinding();
        binding.setId(UUID.randomUUID());
        binding.setTwitchGameId(appGameId);
        binding.setTwitchGameName("Old Game");
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.of(detected));
        when(gameBindingLookup.findByDetectedGame(user, detected)).thenReturn(Optional.of(binding));
        return binding;
    }

    @Test
    void categoryChangedManually_withABinding_mintsBindAndRevertToAppCategory() {
        DetectedGame detected = mock(DetectedGame.class);
        GameBinding binding = bindingFor(detected, "111");
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_MANUALLY)).thenReturn(List.of(
                buttons(TwitchatActionType.BIND_GAME_CATEGORY, TwitchatActionType.REVERT_TO_APP_CATEGORY)));
        when(actionTokenService.generate(any(), any(), any())).thenReturn(UUID.randomUUID());

        dispatcher.onCategoryChangedManually(user, "222", "New Game", "Old Game");

        assertThat(publishedButtons()).containsExactly("BIND_GAME_CATEGORY", "REVERT_TO_APP_CATEGORY");
        verify(actionTokenService).generate(user.getId(), TwitchatActionType.BIND_GAME_CATEGORY,
                Map.of("bindingId", binding.getId().toString(), "newGameId", "222", "newGameName", "New Game"));
        verify(actionTokenService).generate(user.getId(), TwitchatActionType.REVERT_TO_APP_CATEGORY,
                Map.of("gameId", "111", "gameName", "Old Game"));
    }

    @Test
    void categoryChangedManually_withoutGameName_bindsWithAnEmptyName() {
        DetectedGame detected = mock(DetectedGame.class);
        GameBinding binding = bindingFor(detected, "222");
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_MANUALLY)).thenReturn(List.of(
                buttons(TwitchatActionType.BIND_GAME_CATEGORY)));
        when(actionTokenService.generate(any(), any(), any())).thenReturn(UUID.randomUUID());

        dispatcher.onCategoryChangedManually(user, "222", null, null);

        verify(actionTokenService).generate(user.getId(), TwitchatActionType.BIND_GAME_CATEGORY,
                Map.of("bindingId", binding.getId().toString(), "newGameId", "222", "newGameName", ""));
    }

    @Test
    void categoryChangedManually_sameGameAsTheBinding_offersNoRevertToAppCategory() {
        bindingFor(mock(DetectedGame.class), "222");
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_MANUALLY)).thenReturn(List.of(
                buttons(TwitchatActionType.BIND_GAME_CATEGORY, TwitchatActionType.REVERT_TO_APP_CATEGORY)));
        when(actionTokenService.generate(any(), any(), any())).thenReturn(UUID.randomUUID());

        dispatcher.onCategoryChangedManually(user, "222", "New Game", "Old Game");

        assertThat(publishedButtons()).containsExactly("BIND_GAME_CATEGORY");
        verify(actionTokenService, never()).generate(any(), eq(TwitchatActionType.REVERT_TO_APP_CATEGORY), any());
    }

    @Test
    void categoryChangedManually_detectedGameWithoutBinding_mintsNothing_andOnlyLooksUp() {
        DetectedGame detected = mock(DetectedGame.class);
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.of(detected));
        when(gameBindingLookup.findByDetectedGame(user, detected)).thenReturn(Optional.empty());
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_MANUALLY)).thenReturn(List.of(
                buttons(TwitchatActionType.BIND_GAME_CATEGORY, TwitchatActionType.REVERT_TO_APP_CATEGORY)));

        dispatcher.onCategoryChangedManually(user, "222", "New Game", "Old Game");

        assertThat(publishedButtons()).isEmpty();
        verifyNoInteractions(actionTokenService);
        verify(gameBindingLookup).findByDetectedGame(user, detected);
        verifyNoMoreInteractions(gameBindingLookup);
    }

    @Test
    void categoryChangedManually_noGameDetected_mintsNothing() {
        when(gameStateService.getLastKnownGame(user)).thenReturn(Optional.empty());
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_MANUALLY)).thenReturn(List.of(
                buttons(TwitchatActionType.BIND_GAME_CATEGORY, TwitchatActionType.REVERT_TO_APP_CATEGORY)));

        dispatcher.onCategoryChangedManually(user, "222", "New Game", "Old Game");

        assertThat(publishedButtons()).isEmpty();
        verifyNoInteractions(actionTokenService, gameBindingLookup);
    }

    @Test
    void botEnabled_offersDisableBot() {
        when(eventActionService.enabledActions(user, BOT_ENABLED)).thenReturn(List.of(
                buttons(TwitchatActionType.DISABLE_BOT, TwitchatActionType.ENABLE_BOT)));
        when(actionTokenService.generate(any(), any(), any())).thenReturn(UUID.randomUUID());

        dispatcher.onBotToggled(user, true);

        assertThat(publishedButtons()).containsExactly("DISABLE_BOT");
        verify(actionTokenService).generate(user.getId(), TwitchatActionType.DISABLE_BOT, Map.of());
        verify(channelEventPublisher).twitchatDispatch(eq(user.getId()), org.mockito.ArgumentMatchers.argThat(
                dispatch -> dispatch.eventType().equals("BOT_ENABLED")));
    }

    @Test
    void botDisabled_offersEnableBot() {
        when(eventActionService.enabledActions(user, BOT_DISABLED)).thenReturn(List.of(
                buttons(TwitchatActionType.DISABLE_BOT, TwitchatActionType.ENABLE_BOT)));
        when(actionTokenService.generate(any(), any(), any())).thenReturn(UUID.randomUUID());

        dispatcher.onBotToggled(user, false);

        assertThat(publishedButtons()).containsExactly("ENABLE_BOT");
        verify(actionTokenService).generate(user.getId(), TwitchatActionType.ENABLE_BOT, Map.of());
        verify(channelEventPublisher).twitchatDispatch(eq(user.getId()), org.mockito.ArgumentMatchers.argThat(
                dispatch -> dispatch.eventType().equals("BOT_DISABLED")));
    }

    @Test
    void streamStarted_offersDisableBot() {
        when(eventActionService.enabledActions(user, STREAM_STARTED)).thenReturn(List.of(
                buttons(TwitchatActionType.DISABLE_BOT, TwitchatActionType.ENABLE_BOT)));
        when(actionTokenService.generate(any(), any(), any())).thenReturn(UUID.randomUUID());

        dispatcher.onStreamStarted(user);

        assertThat(publishedButtons()).containsExactly("DISABLE_BOT");
        verify(actionTokenService).generate(user.getId(), TwitchatActionType.DISABLE_BOT, Map.of());
    }

    @Test
    void noPayloads_publishesNothing() {
        when(eventActionService.enabledActions(user, STREAM_STARTED)).thenReturn(List.of());
        dispatcher.onStreamStarted(user);
        verifyNoInteractions(channelEventPublisher);
    }

    @Test
    void everyPayloadSkipped_publishesNothing() {
        when(eventActionService.enabledActions(user, BOT_DISABLED)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{action:DISABLE_BOT}}\"}")));
        dispatcher.onBotToggled(user, false);
        verifyNoInteractions(channelEventPublisher);
    }

    @Test
    void widgetDisabled_dispatchesNothing() {
        settings.setEnabled(false);
        dispatcher.onStreamStarted(user);
        verifyNoInteractions(eventActionService, channelEventPublisher);
    }

    @Test
    void noGameDetected_dispatchesItsPayloads() {
        when(eventActionService.enabledActions(user, NO_GAME_DETECTED)).thenReturn(List.of(row("SEND_MESSAGE", "{\"message\":\"Pause\"}")));
        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.NO_GAME_DETECTED, Instant.now(),
                new OutboundData.None()));
        assertThat(published().eventType()).isEqualTo("NO_GAME_DETECTED");
    }

    @Test
    void aFailure_isNeverPropagated() {
        when(eventActionService.enabledActions(user, STREAM_STARTED)).thenThrow(new IllegalStateException("db down"));
        dispatcher.onStreamStarted(user);
        verifyNoInteractions(channelEventPublisher);
    }

    @Test
    void sendTest_usesEphemeralTokensAndFakeVariables_includingDisabledOnes() {
        dispatcher.sendTest(user, CATEGORY_CHANGED_BY_CATAPULT, List.of(
                new TwitchatEventActionDto("SEND_MESSAGE", "FORM", "{\"message\":\"{{GAME_NAME}} {{action:DISABLE_BOT}}\"}", false)));

        String message = (String) published().payloads().getFirst().data().get("message");
        assertThat(message).startsWith("Jeu de test ").doesNotContain("{{");
        verifyNoInteractions(actionTokenService);
    }

    @Test
    void sendTest_widgetDisabled_isAConflict() {
        settings.setEnabled(false);
        assertThatThrownBy(() -> dispatcher.sendTest(user, STREAM_STARTED, List.of()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("409");
    }

    @Test
    void sendTest_validatesFirst() {
        org.mockito.Mockito.doThrow(new TwitchatValidationException(List.of())).when(eventActionService).validate(any(), any(), any());
        assertThatThrownBy(() -> dispatcher.sendTest(user, STREAM_STARTED, List.of()))
                .isInstanceOf(TwitchatValidationException.class);
    }

    @Test
    void onNotification_rendersItsVariables_andReportsItWasSent() {
        when(eventActionService.enabledActions(user, fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NOTIFICATION))
                .thenReturn(List.of(row("CUSTOM_CHAT_MESSAGE",
                        "{\"message\":\"[Catapult] {{NOTIFICATION_TITLE}} — {{NOTIFICATION_BODY}} {{NOTIFICATION_URL}}\",\"actions\":[]}")));

        boolean sent = dispatcher.onNotification(user, "Maintenance", "Ce soir", "https://x.test", "Voir");

        assertThat(sent).isTrue();
        TwitchatDispatch dispatch = published();
        assertThat(dispatch.eventType()).isEqualTo("NOTIFICATION");
        assertThat(dispatch.payloads().getFirst().data().get("message")).isEqualTo("[Catapult] Maintenance — Ce soir https://x.test");
    }

    @Test
    void onNotification_widgetDisabled_sendsNothing() {
        settings.setEnabled(false);

        assertThat(dispatcher.onNotification(user, "T", "B", "", "")).isFalse();
        verifyNoInteractions(channelEventPublisher);
    }

    /** The default message ends with {{NOTIFICATION_URL}}: without a call to action no dangling space is left. */
    @Test
    void onNotification_withoutCallToAction_leavesNoTrailingSpace() {
        when(eventActionService.enabledActions(user, fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NOTIFICATION))
                .thenReturn(List.of(row("CUSTOM_CHAT_MESSAGE",
                        "{\"message\":\"[Catapult] {{NOTIFICATION_TITLE}} — {{NOTIFICATION_BODY}} {{NOTIFICATION_URL}}\",\"actions\":[]}")));

        dispatcher.onNotification(user, "Maintenance", "Ce soir", "", "");

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("[Catapult] Maintenance — Ce soir");
    }

    @Test
    void raidedByMember_rendersTheDefaultPayload_withTheRaiderAndTheirGames() throws Exception {
        String defaultJson = tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(
                TwitchatEventDefaults.chatMessage(RAIDED_BY_MEMBER));
        when(eventActionService.enabledActions(user, RAIDED_BY_MEMBER)).thenReturn(List.of(
                row("CUSTOM_CHAT_MESSAGE", defaultJson),
                row("SEND_MESSAGE", "{\"message\":\"{{RAIDER}} {{SESSION_DURATION}}\"}")));
        Instant raid = Instant.parse("2026-11-20T21:00:00Z");
        SessionRecap recap = SessionRecap.of(List.of(
                segment("1", "Factorio", "Factorio", raid.minus(Duration.ofMinutes(150)), raid.minus(Duration.ofMinutes(60))),
                segment("509658", "Just Chatting", null, raid.minus(Duration.ofMinutes(60)), null)), raid);

        dispatcher.onRaidedByMember(user, "RaiderA", recap);

        TwitchatDispatch dispatch = published();
        assertThat(dispatch.eventType()).isEqualTo("RAIDED_BY_MEMBER");
        Map<String, Object> chat = dispatch.payloads().getFirst().data();
        assertThat(chat.get("message")).isEqualTo(
                "Pendant sa session de stream, RaiderA a joué à :\n- Factorio (Factorio) (1h30)\n- Just Chatting (1h)");
        assertThat(chat.get("icon")).isEqualTo("raid");
        assertThat(chat.get("actions")).isEqualTo(List.of());
        assertThat(dispatch.payloads().get(1).data().get("message")).isEqualTo("RaiderA 2h30");
        verifyNoInteractions(actionTokenService);
    }

    @Test
    void raidedByMember_aFailure_isNeverPropagated() {
        when(eventActionService.enabledActions(user, RAIDED_BY_MEMBER)).thenThrow(new IllegalStateException("db down"));

        dispatcher.onRaidedByMember(user, "RaiderA", new SessionRecap(List.of(), Duration.ZERO));

        verifyNoInteractions(channelEventPublisher);
    }

    @Test
    void sendTest_raidedByMember_fillsTheRaidVariables() {
        dispatcher.sendTest(user, RAIDED_BY_MEMBER, List.of(new TwitchatEventActionDto("SEND_MESSAGE", "FORM",
                "{\"message\":\"{{RAIDER}}|{{GAMES}}|{{SESSION_DURATION}}\"}", true)));

        String message = (String) published().payloads().getFirst().data().get("message");
        assertThat(message.split("\\|")).hasSize(3).allSatisfy(part -> assertThat(part).isNotBlank());
        assertThat(message).doesNotContain("{{");
    }

    @Test
    void raidedByExternalFillsItsVariables() {
        when(eventActionService.enabledActions(user, RAIDED_BY_EXTERNAL)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{RAIDER}}|{{GAMES}}|{{SESSION_DURATION}}|{{PREMIUM_HINT}}\"}")));
        Instant raid = Instant.parse("2026-11-20T21:00:00Z");
        SessionRecap recap = SessionRecap.of(List.of(
                segment("1", "Factorio", "Factorio", raid.minus(Duration.ofMinutes(150)), null)), raid);

        dispatcher.onRaidedByExternal(user, "Foo", recap, "x");

        TwitchatDispatch dispatch = published();
        assertThat(dispatch.eventType()).isEqualTo("RAIDED_BY_EXTERNAL");
        assertThat(dispatch.payloads().getFirst().data().get("message"))
                .isEqualTo("Foo|- Factorio (Factorio) (2h30)|2h30|x");
    }

    @Test
    void raidedByExternal_theDefaultPayload_rendersTheRaidAndTheHint() {
        when(eventActionService.enabledActions(user, RAIDED_BY_EXTERNAL)).thenReturn(List.of(row("SEND_MESSAGE",
                JsonMapper.builder().build().writeValueAsString(TwitchatEventDefaults.chatMessage(RAIDED_BY_EXTERNAL)))));
        Instant raid = Instant.parse("2026-11-20T21:00:00Z");
        SessionRecap recap = SessionRecap.of(List.of(
                segment("1", "Factorio", "Factorio", raid.minus(Duration.ofMinutes(150)), null)), raid);

        dispatcher.onRaidedByExternal(user, "Foo", recap, "Historique complet avec Catapult Premium.");

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("Pendant sa session de "
                + "stream, Foo a joué à :\n- Factorio (Factorio) (2h30)\nDonnées approximatives : Foo n'utilise pas "
                + "Catapult, propose-lui d'essayer ! Historique complet avec Catapult Premium.");
    }

    @Test
    void nullPremiumHintIsEmpty() {
        when(eventActionService.enabledActions(user, RAIDED_BY_EXTERNAL)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"[{{PREMIUM_HINT}}]\"}")));

        dispatcher.onRaidedByExternal(user, "Foo", new SessionRecap(List.of(), Duration.ZERO), null);

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("[]");
    }

    @Test
    void sendTest_raidedByExternal_fillsTheVariablesAndThePremiumHint() {
        dispatcher.sendTest(user, RAIDED_BY_EXTERNAL, List.of(new TwitchatEventActionDto("SEND_MESSAGE", "FORM",
                "{\"message\":\"{{RAIDER}}|{{GAMES}}|{{SESSION_DURATION}}|{{PREMIUM_HINT}}\"}", true)));

        String message = (String) published().payloads().getFirst().data().get("message");
        assertThat(message.split("\\|")).hasSize(4).allSatisfy(part -> assertThat(part).isNotBlank());
        assertThat(message).contains("Historique complet avec Catapult Premium.").doesNotContain("{{");
    }

    private static StreamCategorySegment segment(String categoryId, String categoryName, String gameName,
                                                 Instant start, Instant end) {
        StreamCategorySegment segment = new StreamCategorySegment();
        segment.setCategoryId(categoryId);
        segment.setCategoryName(categoryName);
        segment.setGameName(gameName);
        segment.setStartedAt(start);
        segment.setEndedAt(end);
        return segment;
    }

    @Test
    void outboundCategoryChangedByCatapult_dispatchesLikeTheDirectHook() {
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_BY_CATAPULT)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{PREVIOUS_GAME_NAME}} -> {{GAME_NAME}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.CATEGORY_CHANGED_BY_CATAPULT, Instant.now(),
                new OutboundData.CategoryChange(new OutboundData.GameRef("g2", "Celeste", null, null),
                        new OutboundData.GameRef("g1", "Hades", null, null))));

        TwitchatDispatch dispatch = published();
        assertThat(dispatch.eventType()).isEqualTo("CATEGORY_CHANGED_BY_CATAPULT");
        assertThat(dispatch.payloads().getFirst().data().get("message")).isEqualTo("Hades -> Celeste");
    }

    @Test
    void outboundCategoryChangedManually_dispatchesItsPayloads() {
        when(eventActionService.enabledActions(user, CATEGORY_CHANGED_MANUALLY)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{PREVIOUS_GAME_NAME}} -> {{GAME_NAME}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.CATEGORY_CHANGED_MANUALLY, Instant.now(),
                new OutboundData.CategoryChange(new OutboundData.GameRef("g2", "Celeste", null, null),
                        new OutboundData.GameRef(null, "Hades", null, null))));

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("Hades -> Celeste");
    }

    @Test
    void outboundRaid_usesTheRecapTextAndDisplayName() {
        when(eventActionService.enabledActions(user, RAIDED_BY_MEMBER)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{RAIDER}} {{SESSION_DURATION}}\"}")));
        SessionRecap recap = new SessionRecap(List.of(), Duration.ofMinutes(150));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.RAIDED_BY_MEMBER, Instant.now(),
                new OutboundData.Raid("raider_a", "RaiderA", recap)));

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("RaiderA 2h30");
    }

    @Test
    void outboundStreamStartedAndBotToggled_dispatch() {
        when(eventActionService.enabledActions(user, STREAM_STARTED)).thenReturn(List.of(row("SEND_MESSAGE", "{\"message\":\"Go\"}")));
        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.STREAM_STARTED, Instant.now(),
                new OutboundData.None()));
        assertThat(published().eventType()).isEqualTo("STREAM_STARTED");
    }

    private static final OutboundData.GameRef CS = new OutboundData.GameRef("32399", "Counter-Strike", null, null);
    private static final fr.enimaloc.catapult.event.outbound.Targets TWITCHAT =
            new fr.enimaloc.catapult.event.outbound.Targets(java.util.Set.of(), true);
    private static final OutboundData.StatDelta ELO = new OutboundData.StatDelta("elo", "Elo", "1990", "2010",
            new java.math.BigDecimal("1990"), new java.math.BigDecimal("2010"));

    @Test
    void outboundAchievement_fillsItsVariables() {
        when(eventActionService.enabledActions(user, TwitchatNotificationEventType.ACHIEVEMENT_UNLOCKED)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{ACHIEVEMENT_NAME}}|{{ACHIEVEMENT_DESCRIPTION}}|{{GAME_NAME}}|"
                        + "{{PROVIDER}}|{{RARITY}}|{{POINTS}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.ACHIEVEMENT_UNLOCKED, Instant.now(),
                new OutboundData.AchievementUnlocked(CS, "steam", new OutboundData.AchievementInfo("A", "Ace",
                        "Tuer 5 ennemis", null, new java.math.BigDecimal("4.25"), 10, null)), TWITCHAT));

        assertThat(published().payloads().getFirst().data().get("message"))
                .isEqualTo("Ace|Tuer 5 ennemis|Counter-Strike|steam|4,3 %|10");
    }

    @Test
    void outboundStatChanged_fillsItsVariables() {
        when(eventActionService.enabledActions(user, TwitchatNotificationEventType.STAT_CHANGED)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{STAT_NAME}} {{OLD_VALUE}}>{{NEW_VALUE}} {{GAME_NAME}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.STATS_CHANGED, Instant.now(),
                new OutboundData.StatChanged(CS, "faceit", ELO), TWITCHAT));

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("Elo 1990>2010 Counter-Strike");
    }

    @Test
    void outboundThreshold_fillsItsVariables() {
        when(eventActionService.enabledActions(user, TwitchatNotificationEventType.STAT_THRESHOLD_CROSSED)).thenReturn(
                List.of(row("SEND_MESSAGE", "{\"message\":\"{{STAT_NAME}} {{THRESHOLD}} {{NEW_VALUE}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.STATS_THRESHOLD_CROSSED, Instant.now(),
                new OutboundData.ThresholdCrossed(CS, "faceit", ELO, new java.math.BigDecimal("2000"), "up"), TWITCHAT));

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("Elo 2000 2010");
    }

    @Test
    void twitchatMatchEndedExposesFlatDetailVariables() {
        when(eventActionService.enabledActions(user, TwitchatNotificationEventType.MATCH_ENDED)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{CHAMPION}} {{KDA}} {{LP_DELTA}} {{RESULT}} {{GAME_NAME}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.MATCH_ENDED, Instant.now(),
                new OutboundData.MatchEnded(CS, "riot", "EUW1_1", "win", Instant.now(), 1800, "Victoire",
                        java.util.Map.of("champion", "Ahri", "kda", "8/2/11", "lpDelta", 21)), TWITCHAT));

        assertThat(published().payloads().getFirst().data().get("message"))
                .isEqualTo("Ahri 8/2/11 21 win Counter-Strike");
    }

    @Test
    void twitchatSkipsAGameEventWithoutTargets() {
        // lenient: the action is there to be sent, which a game event without targets must not do
        lenient().when(eventActionService.enabledActions(user, TwitchatNotificationEventType.STAT_CHANGED)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{STAT_NAME}} {{NEW_VALUE}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.STATS_CHANGED, Instant.now(),
                new OutboundData.StatChanged(CS, "faceit", ELO)));

        verifyNoInteractions(channelEventPublisher);
    }

    @Test
    void twitchatSkipsATargetedEventWithoutTwitchat() {
        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.STATS_CHANGED, Instant.now(),
                new OutboundData.StatChanged(CS, "faceit", ELO),
                new fr.enimaloc.catapult.event.outbound.Targets(java.util.Set.of(UUID.randomUUID()), false)));

        verifyNoInteractions(channelEventPublisher, eventActionService);
    }

    @Test
    void twitchatSendsATargetedEventWithTwitchatWhenAnActionIsEnabled() {
        when(eventActionService.enabledActions(user, TwitchatNotificationEventType.STAT_CHANGED)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{STAT_NAME}} {{NEW_VALUE}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.STATS_CHANGED, Instant.now(),
                new OutboundData.StatChanged(CS, "faceit", ELO),
                new fr.enimaloc.catapult.event.outbound.Targets(java.util.Set.of(), true)));

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("Elo 2010");
    }

    @Test
    void liveEventDispatchesItsOwnType() {
        when(eventActionService.enabledActions(user, TwitchatNotificationEventType.ROUND_WON)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{SUMMARY}} | {{GAME_NAME}} | {{SCORE}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.ROUND_WON, Instant.now(),
                new OutboundData.LiveGameEvent(CS, "gsi", "Manche gagnée", Map.of("score", "7-5")), TWITCHAT));

        assertThat(published().payloads().getFirst().data().get("message"))
                .isEqualTo("Manche gagnée | Counter-Strike | 7-5");
    }

    @Test
    void streamVariables_available_inEventMessages() {
        when(eventActionService.enabledActions(user, TwitchatNotificationEventType.ACHIEVEMENT_UNLOCKED)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{ACHIEVEMENT_NAME}} sur {{GAME}} — {{TITLE}} ({{CHANNEL}})"
                        + "{{HAS_GAME ? [[ en jeu]] : [[]]}}{{IS_MATURE ? [[ 18+]] : [[]]}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.ACHIEVEMENT_UNLOCKED, Instant.now(),
                new OutboundData.AchievementUnlocked(CS, "steam", new OutboundData.AchievementInfo("A", "Ace",
                        null, null, null, null, null)), TWITCHAT));

        assertThat(published().payloads().getFirst().data().get("message"))
                .isEqualTo("Ace sur Counter-Strike — Mon live (streamer) en jeu");
        verify(streamVariables).forEvent(user, "Counter-Strike");
    }

    @Test
    void anEventWithoutGame_namesTheStreamsGame() {
        when(eventActionService.enabledActions(user, TwitchatNotificationEventType.KILL_SCORED)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{GAME_NAME}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.KILL_SCORED, Instant.now(),
                new OutboundData.LiveGameEvent(null, "gsi", "Kill", null), TWITCHAT));

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("Stream game");
        verify(streamVariables).forEvent(user, null);
    }

    @Test
    void aVariableOfTheEventItLacks_rendersEmpty_anUnknownOneAsTyped() {
        when(eventActionService.enabledActions(user, TwitchatNotificationEventType.KILL_SCORED)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"[{{STREAK}}] {{WEAPON}} {{NOPE}} {{ACHIEVEMENT_NAME}}"
                        + "{{HAS_STREAK ? [[ streak]] : [[ no streak]]}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.KILL_SCORED, Instant.now(),
                new OutboundData.LiveGameEvent(CS, "gsi", "Kill", Map.of("weapon", "ak47")), TWITCHAT));

        assertThat(published().payloads().getFirst().data().get("message"))
                .isEqualTo("[] ak47 {{NOPE}} {{ACHIEVEMENT_NAME}} no streak");
    }

    @Test
    void aDetailNamedLikeAStreamVariable_neverReplacesIt() {
        when(eventActionService.enabledActions(user, TwitchatNotificationEventType.KILL_SCORED)).thenReturn(List.of(
                row("SEND_MESSAGE", "{\"message\":\"{{CHANNEL}} {{TITLE}}\"}")));

        dispatcher.onOutboundEvent(new OutboundEvent(user, OutboundEventType.KILL_SCORED, Instant.now(),
                new OutboundData.LiveGameEvent(CS, "gsi", "Kill", Map.of("channel", "x", "title", "y")), TWITCHAT));

        assertThat(published().payloads().getFirst().data().get("message")).isEqualTo("streamer Mon live");
    }

    @Test
    void noPayload_readsNoStreamValue() {
        when(eventActionService.enabledActions(user, STREAM_STARTED)).thenReturn(List.of());

        dispatcher.onStreamStarted(user);

        verifyNoInteractions(streamVariables);
    }

    @Test
    void everyLiveTypeHasItsTwitchatType() {
        for (OutboundEventType type : OutboundEventType.values()) {
            if (type.live()) {
                assertThat(TwitchatEventDispatcher.twitchatType(type).name()).isEqualTo(type.name());
            }
        }
    }
}
