package fr.enimaloc.catapult.service.notification;

import fr.enimaloc.catapult.api.error.TemplateInvalidException;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateProblem;
import fr.enimaloc.catapult.common.twitchat.TwitchatCatalog;
import fr.enimaloc.catapult.common.twitchat.TwitchatPayloadValidator;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.twitchat.TwitchatEventAction;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.domain.twitchat.TwitchatPayloadMode;
import fr.enimaloc.catapult.domain.twitchat.TwitchatWidgetSettings;
import fr.enimaloc.catapult.repository.twitchat.TwitchatEventActionRepository;
import fr.enimaloc.catapult.repository.twitchat.TwitchatWidgetSettingsRepository;
import fr.enimaloc.catapult.service.template.StreamVariables;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.ACHIEVEMENT_UNLOCKED;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NO_GAME_DETECTED;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.RAIDED_BY_MEMBER;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.STREAM_STARTED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TwitchatEventActionServiceTest {

    @Mock TwitchatEventActionRepository repository;
    @Mock TwitchatWidgetSettingsRepository widgetSettingsRepository;
    @Mock JdbcTemplate jdbc;
    @Mock StreamVariables streamVariables;

    TwitchatEventActionService service;
    UserAccount user;
    TwitchatWidgetSettings settings;

    @BeforeEach
    void setUp() {
        TwitchatCatalog catalog = TwitchatCatalog.load();
        service = new TwitchatEventActionService(repository, widgetSettingsRepository, jdbc,
                new TwitchatPayloadValidator(catalog), streamVariables);
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        settings = new TwitchatWidgetSettings();
        settings.setUser(user);
        settings.setEnabled(true);
        lenient().when(streamVariables.openExperiments(user)).thenReturn(Set.of());
    }

    @Test
    void replace_withAnUnknownVariable_isRefusedWithItsJsonPath_touchingNothing() {
        assertThatThrownBy(() -> service.replace(user, STREAM_STARTED, List.of(
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{\"message\":\"{{GAME_NAME}}\"}", true),
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{\"message\":\"on {{NOPE}}\"}", true))))
                .isInstanceOfSatisfying(TemplateInvalidException.class, e ->
                        assertThat(e.problems()).singleElement().satisfies(problem -> {
                            assertThat(problem.path()).isEqualTo("$[1].message");
                            assertThat(problem.problem().code()).isEqualTo(TemplateProblem.Code.UNKNOWN_VARIABLE);
                            assertThat(problem.problem().name()).isEqualTo("NOPE");
                            assertThat(problem.problem().start()).isEqualTo(3);
                        }));
        verify(repository, never()).deleteAllOfEvent(any(), any());
    }

    @Test
    void replace_acceptsTheEventsVariables_theStreams_andConditions() {
        service.replace(user, ACHIEVEMENT_UNLOCKED, List.of(new TwitchatEventActionDto("SEND_MESSAGE", "RAW", """
                {"message":"{{ACHIEVEMENT_NAME}} {{CHANNEL}} {{TITLE}} {{POINTS >= 10 ? [[!]] : [[]]}}",
                 "url":"{{BASE_URL}}/a/{{action:DISABLE_BOT}}"}""", true)));

        verify(repository).deleteAllOfEvent(user, ACHIEVEMENT_UNLOCKED);
    }

    @Test
    void replace_anotherEventsVariable_isRefused() {
        assertThatThrownBy(() -> service.replace(user, STREAM_STARTED, List.of(
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{\"message\":\"{{ACHIEVEMENT_NAME}}\"}", true))))
                .isInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void replace_anExperimentsVariable_onlyWithTheExperiment() {
        List<TwitchatEventActionDto> drops = List.of(
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{\"message\":\"{{DROP_NAME}}\"}", true));

        assertThatThrownBy(() -> service.replace(user, STREAM_STARTED, drops))
                .isInstanceOf(TemplateInvalidException.class);

        when(streamVariables.openExperiments(user)).thenReturn(Set.of(TemplateCatalog.DROPS_EXPERIMENT));
        service.replace(user, STREAM_STARTED, drops);
        verify(repository).deleteAllOfEvent(user, STREAM_STARTED);
    }

    @Test
    void validate_ofATest_refusesTheTemplatesToo() {
        assertThatThrownBy(() -> service.validate(user, STREAM_STARTED, List.of(
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{\"{{NOPE}}\":1}", true))))
                .isInstanceOfSatisfying(TemplateInvalidException.class, e ->
                        assertThat(e.problems()).extracting(problem -> problem.path()).containsExactly("$[0]['{{NOPE}}']"));
    }

    @Test
    void replace_deletesTheEventFirst_thenSavesInOrder() {
        service.replace(user, STREAM_STARTED, List.of(
                new TwitchatEventActionDto("SEND_MESSAGE", "FORM", "{\"message\":\"a\"}", true),
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{\"x\":1}", false)));

        var inOrder = org.mockito.Mockito.inOrder(repository);
        inOrder.verify(repository).deleteAllOfEvent(user, STREAM_STARTED);
        ArgumentCaptor<TwitchatEventAction> saved = ArgumentCaptor.forClass(TwitchatEventAction.class);
        inOrder.verify(repository, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).extracting(TwitchatEventAction::getPosition, TwitchatEventAction::getMode, TwitchatEventAction::isEnabled)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(0, TwitchatPayloadMode.FORM, true),
                        org.assertj.core.groups.Tuple.tuple(1, TwitchatPayloadMode.RAW, false));
    }

    @Test
    void replace_withTooManyPayloads_isRefusedBeforeTouchingAnything() {
        List<TwitchatEventActionDto> payloads = java.util.Collections.nCopies(
                TwitchatEventActionService.MAX_ACTIONS_PER_EVENT + 1,
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{}", true));

        assertThatThrownBy(() -> service.replace(user, STREAM_STARTED, payloads))
                .isInstanceOfSatisfying(TwitchatValidationException.class, e ->
                        assertThat(e.errors()).singleElement().satisfies(error ->
                                assertThat(error.index()).isEqualTo(TwitchatEventActionService.MAX_ACTIONS_PER_EVENT)));
        verify(repository, never()).deleteAllOfEvent(any(), any());
    }

    @Test
    void replace_withAnOversizedPayload_isRefused() {
        String huge = "{\"message\":\"" + "a".repeat(TwitchatEventActionService.MAX_DATA_JSON_LENGTH) + "\"}";

        assertThatThrownBy(() -> service.replace(user, STREAM_STARTED, List.of(
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", "{}", true),
                new TwitchatEventActionDto("SEND_MESSAGE", "RAW", huge, true))))
                .isInstanceOfSatisfying(TwitchatValidationException.class, e ->
                        assertThat(e.errors()).singleElement().satisfies(error -> {
                            assertThat(error.index()).isEqualTo(1);
                            assertThat(error.field()).isEqualTo("dataJson");
                        }));
        verify(repository, never()).deleteAllOfEvent(any(), any());
    }

    @Test
    void replace_withANullPayload_isRefused() {
        List<TwitchatEventActionDto> payloads = new java.util.ArrayList<>();
        payloads.add(null);

        assertThatThrownBy(() -> service.replace(user, STREAM_STARTED, payloads))
                .isInstanceOf(TwitchatValidationException.class);
    }

    @Test
    void replace_withAnInvalidPayload_touchesNothing() {
        assertThatThrownBy(() -> service.replace(user, STREAM_STARTED,
                List.of(new TwitchatEventActionDto("SEND_MESSAGE", "FORM", "{}", true))))
                .isInstanceOf(TwitchatValidationException.class)
                .satisfies(e -> assertThat(((TwitchatValidationException) e).errors()).hasSize(1));
        verify(repository, never()).deleteAllOfEvent(any(), any());
    }

    @Test
    void all_listsEveryEvent_evenEmpty() {
        TwitchatEventAction action = new TwitchatEventAction();
        action.setEventType(STREAM_STARTED);
        when(repository.findByUserOrderByPositionAsc(user)).thenReturn(List.of(action));

        var all = service.all(user);
        assertThat(all).containsKeys(STREAM_STARTED, NO_GAME_DETECTED);
        assertThat(all.get(STREAM_STARTED)).containsExactly(action);
        assertThat(all.get(NO_GAME_DETECTED)).isEmpty();
    }

    @Test
    void ensureInitialized_convertsActivePresets_andSeedsDefaultsForTheOthers() {
        when(widgetSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
        when(repository.existsByUser(user)).thenReturn(false);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(true);
        doAnswer(invocation -> {
            RowCallbackHandler handler = invocation.getArgument(1);
            java.sql.ResultSet rs = org.mockito.Mockito.mock(java.sql.ResultSet.class);
            when(rs.getString("event_type")).thenReturn("STREAM_STARTED");
            when(rs.getString("payload_json")).thenReturn("{\"message\":\"Custom live\"}");
            handler.processRow(rs);
            return null;
        }).when(jdbc).query(anyString(), any(RowCallbackHandler.class), eq(user.getId()));

        service.ensureInitialized(user);

        ArgumentCaptor<TwitchatEventAction> saved = ArgumentCaptor.forClass(TwitchatEventAction.class);
        verify(repository, atLeastOnce()).save(saved.capture());
        assertThat(saved.getAllValues()).hasSize(7)
                .allSatisfy(a -> assertThat(a.getAction()).isEqualTo("CUSTOM_CHAT_MESSAGE"));
        assertThat(saved.getAllValues()).filteredOn(a -> a.getEventType() == STREAM_STARTED)
                .singleElement().satisfies(a -> assertThat(a.getDataJson()).contains("Custom live"));
        assertThat(settings.isEventActionsInitialized()).isTrue();
        verify(widgetSettingsRepository).save(settings);
    }

    @Test
    void ensureInitialized_convertsALegacyPresetsTexts_toTheTemplateLanguage() {
        when(widgetSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
        when(repository.existsByUser(user)).thenReturn(false);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(true);
        doAnswer(invocation -> {
            RowCallbackHandler handler = invocation.getArgument(1);
            java.sql.ResultSet rs = org.mockito.Mockito.mock(java.sql.ResultSet.class);
            when(rs.getString("event_type")).thenReturn("CATEGORY_CHANGED_MANUALLY");
            when(rs.getString("payload_json")).thenReturn("{\"message\":\"Now {{gameName}} on {{ channel }} "
                    + "{{HAS_GAME ? [[a]] : [[b]]}}\",\"actions\":[{\"label\":\"{{previousGameName}}\","
                    + "\"url\":\"{{baseUrl}}/a/{{action:BIND_GAME_CATEGORY}}\"}]}");
            handler.processRow(rs);
            return null;
        }).when(jdbc).query(anyString(), any(RowCallbackHandler.class), eq(user.getId()));

        service.ensureInitialized(user);

        ArgumentCaptor<TwitchatEventAction> saved = ArgumentCaptor.forClass(TwitchatEventAction.class);
        verify(repository, atLeastOnce()).save(saved.capture());
        assertThat(saved.getAllValues())
                .filteredOn(a -> a.getEventType() == TwitchatNotificationEventType.CATEGORY_CHANGED_MANUALLY)
                .singleElement().satisfies(a -> assertThat(a.getDataJson())
                        .contains("Now {{GAME_NAME}} on {{ CHANNEL }} \\\\{{HAS_GAME ? [[a]] : [[b]]}}")
                        .contains("\"label\":\"{{PREVIOUS_GAME_NAME}}\"")
                        .contains("{{BASE_URL}}/a/{{action:BIND_GAME_CATEGORY}}")
                        .doesNotContain("gameName", "channel", "baseUrl"));
    }

    @Test
    void ensureInitialized_withoutLegacyTables_seedsDefaults_withoutQueryingThem() {
        when(widgetSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
        when(repository.existsByUser(user)).thenReturn(false);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(false);

        service.ensureInitialized(user);

        verify(repository, org.mockito.Mockito.times(7)).save(any());
        verify(jdbc, never()).query(anyString(), any(RowCallbackHandler.class), eq(user.getId()));
    }

    @Test
    void ensureInitialized_skipsAnUnknownLegacyEvent_andStillSeedsTheOthers() {
        when(widgetSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
        when(repository.existsByUser(user)).thenReturn(false);
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(true);
        doAnswer(invocation -> {
            RowCallbackHandler handler = invocation.getArgument(1);
            java.sql.ResultSet rs = org.mockito.Mockito.mock(java.sql.ResultSet.class);
            when(rs.getString("event_type")).thenReturn("REMOVED_EVENT");
            handler.processRow(rs);
            return null;
        }).when(jdbc).query(anyString(), any(RowCallbackHandler.class), eq(user.getId()));

        service.ensureInitialized(user);

        verify(repository, org.mockito.Mockito.times(7)).save(any());
        assertThat(settings.isEventActionsInitialized()).isTrue();
    }

    @Test
    void ensureInitialized_isANoOpOnceDone_orWhenRowsExist() {
        settings.setEventActionsInitialized(true);
        when(widgetSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
        service.ensureInitialized(user);
        verify(repository, never()).save(any());

        settings.setEventActionsInitialized(false);
        when(repository.existsByUser(user)).thenReturn(true);
        service.ensureInitialized(user);
        verify(repository, never()).save(any());
        assertThat(settings.isEventActionsInitialized()).isTrue();
    }

    @Test
    void deleteAllOfUser_deletesTheActions_thenTheLegacyPresets_activeOnesFirst() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class))).thenReturn(true);

        service.deleteAllOfUser(user);

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(repository, jdbc);
        order.verify(repository).deleteAllOfUser(user);
        order.verify(jdbc).update("DELETE FROM twitchat_active_preset WHERE user_id = ?", user.getId());
        order.verify(jdbc).update("DELETE FROM twitchat_payload_preset WHERE user_id = ?", user.getId());
    }

    @Test
    void deleteAllOfUser_withoutLegacyTables_deletesOnlyTheActions() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class)))
                .thenThrow(new DataAccessResourceFailureException("no to_regclass"));

        service.deleteAllOfUser(user);

        verify(repository).deleteAllOfUser(user);
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void ensureNotificationPayload_givesAnInitializedAccountWithoutOneTheDefault() {
        settings.setEventActionsInitialized(true);
        when(widgetSettingsRepository.findById(user.getId())).thenReturn(java.util.Optional.of(settings));
        when(repository.existsByUserAndEventType(user, fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NOTIFICATION))
                .thenReturn(false);

        service.ensureNotificationPayload(user);

        ArgumentCaptor<TwitchatEventAction> saved = ArgumentCaptor.forClass(TwitchatEventAction.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getEventType()).isEqualTo(fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NOTIFICATION);
        assertThat(saved.getValue().isEnabled()).isTrue();
        assertThat(saved.getValue().getDataJson()).contains("{{NOTIFICATION_TITLE}}");
    }

    @Test
    void ensureNotificationPayload_keepsAnExistingOne_andLeavesUninitializedAccountsToTheirSeeding() {
        settings.setEventActionsInitialized(true);
        when(widgetSettingsRepository.findById(user.getId())).thenReturn(java.util.Optional.of(settings));
        when(repository.existsByUserAndEventType(user, fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NOTIFICATION))
                .thenReturn(true);
        service.ensureNotificationPayload(user);

        settings.setEventActionsInitialized(false);
        service.ensureNotificationPayload(user);

        verify(repository, never()).save(any());
    }

    @Test
    void existingAccountsGetTheRaidPayload() {
        settings.setEventActionsInitialized(true);
        when(widgetSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
        when(repository.existsByUserAndEventType(user, RAIDED_BY_MEMBER)).thenReturn(false);

        service.ensurePayload(user, RAIDED_BY_MEMBER);

        ArgumentCaptor<TwitchatEventAction> saved = ArgumentCaptor.forClass(TwitchatEventAction.class);
        verify(repository).save(saved.capture());
        assertThat(saved.getValue().getEventType()).isEqualTo(RAIDED_BY_MEMBER);
        assertThat(saved.getValue().getAction()).isEqualTo("CUSTOM_CHAT_MESSAGE");
        assertThat(saved.getValue().isEnabled()).isTrue();
        assertThat(saved.getValue().getDataJson()).contains("{{RAIDER}}").contains("{{GAMES}}");
    }

    @Test
    void ensurePayload_keepsAnExistingList_andLeavesUninitializedAccountsToTheirSeeding() {
        settings.setEventActionsInitialized(true);
        when(widgetSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
        when(repository.existsByUserAndEventType(user, RAIDED_BY_MEMBER)).thenReturn(true);
        service.ensurePayload(user, RAIDED_BY_MEMBER);

        settings.setEventActionsInitialized(false);
        service.ensurePayload(user, RAIDED_BY_MEMBER);

        verify(repository, never()).save(any());
    }

    /** Existing accounts got the raid payload once from V122: startup never brings a removed one back. */
    @Test
    void aDeletedRaidPayloadIsNotSeededAgain() {
        settings.setEventActionsInitialized(true);
        when(widgetSettingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
        when(widgetSettingsRepository.findUsersAwaitingEventActions()).thenReturn(List.of(user));

        new TwitchatEventActionsBootstrap(widgetSettingsRepository, service).run();
        service.ensureInitialized(user);

        verify(repository, never()).save(any());
        verify(repository, never()).existsByUserAndEventType(any(), eq(RAIDED_BY_MEMBER));
    }
}
