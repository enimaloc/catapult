package fr.enimaloc.catapult.service.template;

import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.template.StreamTemplateState;
import fr.enimaloc.catapult.domain.title.StreamTitleState;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
import fr.enimaloc.catapult.repository.template.StreamTemplateStateRepository;
import fr.enimaloc.catapult.repository.title.StreamTitleStateRepository;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.drops.DropCampaign;
import fr.enimaloc.catapult.service.drops.DropsCatalog;
import fr.enimaloc.catapult.service.drops.DropsGate;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import fr.enimaloc.catapult.service.gueststar.GuestStarConsent;
import fr.enimaloc.catapult.service.gueststar.GuestStarRoster;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StreamVariablesTest {

    @Mock StreamTemplateStateRepository repository;
    @Mock UserSettingsRepository settingsRepository;
    @Mock StreamStateService streamStateService;
    @Mock StreamTitleStateRepository titleStateRepository;
    @Mock ExperimentService experimentService;
    @Mock DropsGate dropsGate;
    @Mock DropsCatalog dropsCatalog;
    @Mock GuestStarRoster roster;
    @Mock GuestStarConsent consent;

    StreamTemplateStates states;
    StreamVariables variables;
    UserAccount user;
    StreamTemplateState row;
    AtomicLong clock = new AtomicLong();

    @BeforeEach
    void setUp() {
        states = new StreamTemplateStates(repository, settingsRepository, streamStateService);
        states.nanos = clock::get;
        variables = new StreamVariables(states, titleStateRepository, settingsRepository, experimentService, dropsGate,
                dropsCatalog, roster, consent);
        ReflectionTestUtils.setField(variables, "webUrl", "https://catapult.example/");
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setTwitchId("42");
        user.setTwitchUsername("streamer");
        when(streamStateService.isLive(user)).thenReturn(true);
        row = new StreamTemplateState(user.getId());
        row.setGameName("Factorio");
        row.setCategoryId("33214");
        row.setCategory("Factorio (Twitch)");
        row.setTitle("Building");
        row.setMature(true);
        row.setTw(true);
        when(repository.findById(user.getId())).thenReturn(Optional.of(row));
    }

    @Test
    void liveValues_comeFromTheState() {
        TemplateValues values = variables.forEvent(user, null);

        assertThat(values.value("GAME_NAME")).isEqualTo("Factorio");
        assertThat(values.value("CATEGORY")).isEqualTo("Factorio (Twitch)");
        assertThat(values.value("TITLE")).isEqualTo("Building");
        assertThat(values.value("CHANNEL")).isEqualTo("streamer");
        assertThat(values.value("BASE_URL")).isEqualTo("https://catapult.example");
        assertThat(values.condition("HAS_GAME")).isTrue();
        assertThat(values.condition("IS_MATURE")).isTrue();
        assertThat(values.condition("HAS_TW")).isTrue();
        assertThat(values.condition("IS_CUSTOM")).isFalse();
        assertThat(values.value("fooBar")).isNull();
        assertThat(values.condition("NOPE")).isNull();
    }

    @Test
    void offline_valuesEmpty_conditionsFalse() {
        when(repository.findById(user.getId())).thenReturn(Optional.empty());

        TemplateValues values = variables.forEvent(user, null);

        for (String name : List.of("GAME_NAME", "CATEGORY", "TITLE", "ORIGINAL_TITLE", "DROP_NAME", "DROP_END",
                "GUEST_STARS", "@GUEST_STARS")) {
            assertThat(values.value(name)).as(name).isEmpty();
        }
        for (String name : List.of("DROP_ENABLED", "HAS_GAME", "IS_CUSTOM", "IS_INCOMPLETE", "IS_NO_GAME", "HAS_TW",
                "IS_MATURE", "HAS_GUEST_STARS")) {
            assertThat(values.condition(name)).as(name).isFalse();
        }
        assertThat(values.value("CHANNEL")).isEqualTo("streamer");
        assertThat(values.value("BASE_URL")).isEqualTo("https://catapult.example");
    }

    @Test
    void offline_anEventsGame_hasAGame() {
        when(repository.findById(user.getId())).thenReturn(Optional.empty());

        TemplateValues values = variables.forEvent(user, "Counter-Strike 2");

        assertThat(values.value("GAME_NAME")).isEqualTo("Counter-Strike 2");
        assertThat(values.condition("HAS_GAME")).isTrue();
        assertThat(values.condition("IS_NO_GAME")).isFalse();
        assertThat(values.value("CATEGORY")).isEmpty();
    }

    @Test
    void offline_theNoGameCategory_hasNoGame() {
        when(repository.findById(user.getId())).thenReturn(Optional.empty());
        UserSettings settings = new UserSettings();
        settings.setNoGameTwitchGameName("Just Chatting");
        when(settingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));

        TemplateValues values = variables.forEvent(user, "just chatting");

        assertThat(values.value("GAME_NAME")).isEqualTo("just chatting");
        assertThat(values.condition("HAS_GAME")).isFalse();
        assertThat(values.condition("IS_NO_GAME")).isTrue();
        assertThat(variables.forEvent(user, "Counter-Strike 2").condition("IS_NO_GAME")).isFalse();
    }

    @Test
    void eventGame_overridesStreamGame() {
        TemplateValues values = variables.forEvent(user, "Counter-Strike 2");

        assertThat(values.value("GAME_NAME")).isEqualTo("Counter-Strike 2");
        assertThat(values.value("CATEGORY")).isEqualTo("Factorio (Twitch)");
    }

    @Test
    void streamValues_readOncePerDispatchBatch() {
        DropCampaign drop = new DropCampaign("d", "Big drop", "33214", "Factorio", Instant.EPOCH, null, null, null,
                false, Set.of());
        when(dropsCatalog.runningFor("42", "33214")).thenReturn(List.of(drop));
        when(dropsGate.isAvailableReadOnly(user)).thenReturn(true);
        when(experimentService.isRolledOut(user, "stream.title.guest_stars")).thenReturn(true);
        when(consent.hasScope(user)).thenReturn(true);
        when(roster.names(user.getId())).thenReturn(Optional.of("Ann"));
        when(roster.mentions(user.getId())).thenReturn(Optional.of("@ann"));
        when(titleStateRepository.findById(user.getId())).thenReturn(Optional.empty());

        for (int i = 0; i < 30; i++) {
            TemplateValues values = variables.forEvent(user, null);
            assertThat(values.value("GAME_NAME")).isEqualTo("Factorio");
            assertThat(values.value("ORIGINAL_TITLE")).isEqualTo("Building");
            assertThat(values.value("DROP_NAME")).isEqualTo("Big drop");
            assertThat(values.condition("DROP_ENABLED")).isTrue();
            assertThat(values.value("GUEST_STARS")).isEqualTo("Ann");
            assertThat(values.condition("HAS_GUEST_STARS")).isTrue();
            clock.addAndGet(10_000_000); // 10 ms
        }

        verify(repository, times(1)).findById(user.getId());
        verify(dropsGate, times(1)).isAvailableReadOnly(user);
        verify(experimentService, times(1)).isRolledOut(user, "stream.title.guest_stars");
        verify(consent, times(1)).hasScope(user);
        verify(titleStateRepository, times(1)).findById(user.getId());
    }

    @Test
    void streamValues_aMessageWithoutThem_readsNoExperimentConsentOrTitle() {
        when(dropsGate.isAvailableReadOnly(user)).thenReturn(true);
        when(experimentService.isRolledOut(user, "stream.title.guest_stars")).thenReturn(true);
        when(consent.hasScope(user)).thenReturn(true);

        for (int i = 0; i < 30; i++) {
            TemplateValues values = variables.forEvent(user, null);
            assertThat(values.value("GAME_NAME")).isEqualTo("Factorio");
            assertThat(values.value("CHANNEL")).isEqualTo("streamer");
            assertThat(values.condition("HAS_GAME")).isTrue();
            clock.addAndGet(10_000_000); // 10 ms
        }

        verify(dropsGate, never()).isAvailableReadOnly(any());
        verify(experimentService, never()).isRolledOut(any(), anyString());
        verify(consent, never()).hasScope(any());
        verify(titleStateRepository, never()).findById(any());
    }

    @Test
    void streamValues_theExperimentsAreAskedAgainAfterTheSecond() {
        assertThat(variables.forEvent(user, null).value("GUEST_STARS")).isEmpty();
        when(experimentService.isRolledOut(user, "stream.title.guest_stars")).thenReturn(true);
        when(consent.hasScope(user)).thenReturn(true);
        when(roster.names(user.getId())).thenReturn(Optional.of("Ann"));
        assertThat(variables.forEvent(user, null).value("GUEST_STARS")).as("kept a second").isEmpty();

        clock.addAndGet(1_100_000_000L);

        assertThat(variables.forEvent(user, null).value("GUEST_STARS")).isEqualTo("Ann");
    }

    @Test
    void streamValues_readAgainAfterTheSecond() {
        variables.forEvent(user, null);
        clock.addAndGet(1_100_000_000L);
        variables.forEvent(user, null);

        verify(repository, times(2)).findById(user.getId());
    }

    @Test
    void writing_dropsTheKeptRead() {
        assertThat(variables.forEvent(user, null).value("TITLE")).isEqualTo("Building");
        row.setTitle("New title");
        states.recordChannelUpdate(user, "New title", "33214", "Factorio (Twitch)", false);

        assertThat(variables.forEvent(user, null).value("TITLE")).isEqualTo("New title");
        verify(repository, times(2)).findById(user.getId());
    }

    @Test
    void originalTitle_isTheStreamersOwnWhileTheTitleIsTheOneSent() {
        StreamTitleState remembered = new StreamTitleState(user.getId());
        remembered.setOriginalTitle("My own");
        remembered.setLastSentTitle("Building");
        when(titleStateRepository.findById(user.getId())).thenReturn(Optional.of(remembered));

        assertThat(variables.forEvent(user, null).value("ORIGINAL_TITLE")).isEqualTo("My own");

        remembered.setLastSentTitle("Something else");
        clock.addAndGet(1_100_000_000L); // the remembered title is kept a second
        assertThat(variables.forEvent(user, null).value("ORIGINAL_TITLE")).isEqualTo("Building");
    }

    @Test
    void dropsAndGuests_onlyForAMemberWhoseExperimentsAreOpen_andNeverAssigned() {
        DropCampaign drop = new DropCampaign("d", "Big drop", "33214", "Factorio", Instant.EPOCH,
                Instant.parse("2026-12-31T12:00:00Z"), null, null, false, Set.of());
        when(dropsCatalog.runningFor("42", "33214")).thenReturn(List.of(drop));
        when(roster.names(user.getId())).thenReturn(Optional.of("Ann, Bob"));
        when(roster.mentions(user.getId())).thenReturn(Optional.of("@ann, @bob"));

        TemplateValues closed = variables.forEvent(user, null);
        assertThat(closed.value("DROP_NAME")).isEmpty();
        assertThat(closed.value("GUEST_STARS")).isEmpty();
        assertThat(closed.condition("DROP_ENABLED")).isFalse();
        assertThat(closed.condition("HAS_GUEST_STARS")).isFalse();

        when(dropsGate.isAvailableReadOnly(user)).thenReturn(true);
        when(experimentService.isRolledOut(user, "stream.title.guest_stars")).thenReturn(true);
        when(consent.hasScope(user)).thenReturn(true);
        clock.addAndGet(1_100_000_000L); // the closed answers are kept a second
        TemplateValues open = variables.forEvent(user, null);
        assertThat(open.value("DROP_NAME")).isEqualTo("Big drop");
        assertThat(open.value("DROP_END")).isEqualTo("31/12");
        assertThat(open.condition("DROP_ENABLED")).isTrue();
        assertThat(open.value("GUEST_STARS")).isEqualTo("Ann, Bob");
        assertThat(open.value("@GUEST_STARS")).isEqualTo("@ann, @bob");
        assertThat(open.condition("HAS_GUEST_STARS")).isTrue();
        verify(dropsGate, never()).isAvailableFor(any());
        verify(experimentService, never()).evaluateGate(any(), anyString());
    }

    @Test
    void openExperiments_areTheOnesTheValuesRead_neverAssigned() {
        assertThat(variables.openExperiments(user)).isEmpty();

        when(dropsGate.isAvailableReadOnly(user)).thenReturn(true);
        assertThat(variables.openExperiments(user)).containsExactly(TemplateCatalog.DROPS_EXPERIMENT);

        when(experimentService.isRolledOut(user, "stream.title.guest_stars")).thenReturn(true);
        assertThat(variables.openExperiments(user)).containsExactlyInAnyOrder(TemplateCatalog.DROPS_EXPERIMENT,
                TemplateCatalog.GUEST_STARS_EXPERIMENT);
        verify(dropsGate, never()).isAvailableFor(any());
        verify(experimentService, never()).evaluateGate(any(), anyString());
    }
}
