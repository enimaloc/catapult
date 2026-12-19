package fr.enimaloc.catapult.service.template;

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
        variables = new StreamVariables(states, titleStateRepository, experimentService, dropsGate, dropsCatalog,
                roster, consent);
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
    void eventGame_overridesStreamGame() {
        TemplateValues values = variables.forEvent(user, "Counter-Strike 2");

        assertThat(values.value("GAME_NAME")).isEqualTo("Counter-Strike 2");
        assertThat(values.value("CATEGORY")).isEqualTo("Factorio (Twitch)");
    }

    @Test
    void streamValues_readOncePerDispatchBatch() {
        for (int i = 0; i < 30; i++) {
            TemplateValues values = variables.forEvent(user, null);
            assertThat(values.value("GAME_NAME")).isEqualTo("Factorio");
            clock.addAndGet(10_000_000); // 10 ms
        }

        verify(repository, times(1)).findById(user.getId());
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
        // the read, the write's own, then a fresh read: no copy kept across a write
        verify(repository, times(3)).findById(user.getId());
        verify(repository, times(1)).save(any());
    }

    @Test
    void originalTitle_isTheStreamersOwnWhileTheTitleIsTheOneSent() {
        StreamTitleState remembered = new StreamTitleState(user.getId());
        remembered.setOriginalTitle("My own");
        remembered.setLastSentTitle("Building");
        when(titleStateRepository.findById(user.getId())).thenReturn(Optional.of(remembered));

        assertThat(variables.forEvent(user, null).value("ORIGINAL_TITLE")).isEqualTo("My own");

        remembered.setLastSentTitle("Something else");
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
    void recordCategoryApplied_keepsTheBindingFlags() {
        when(repository.findById(user.getId())).thenReturn(Optional.empty());
        UserSettings settings = new UserSettings();
        when(settingsRepository.findById(user.getId())).thenReturn(Optional.of(settings));
        GameBinding binding = new GameBinding();
        binding.setSourceName("custom:night");
        binding.setGameName("Night stream");
        binding.setTwitchGameId("509658");
        binding.setTwitchGameName("Just Chatting");
        binding.setCclEnabled(true);
        binding.setCcls(Set.of("MatureGame"));

        states.recordCategoryApplied(user, binding);

        org.mockito.ArgumentCaptor<StreamTemplateState> saved =
                org.mockito.ArgumentCaptor.forClass(StreamTemplateState.class);
        verify(repository).save(saved.capture());
        StreamTemplateState state = saved.getValue();
        assertThat(state.getGameName()).isEqualTo("Night stream");
        assertThat(state.getCategoryId()).isEqualTo("509658");
        assertThat(state.getCategory()).isEqualTo("Just Chatting");
        assertThat(state.isCustom()).isTrue();
        assertThat(state.isMature()).isTrue();
        assertThat(state.isNoGame()).isFalse();
        assertThat(state.isIncomplete()).isFalse();
    }

    @Test
    void recordChannelUpdate_onAnOtherCategory_forgetsTheBindingFlags() {
        row.setCustom(true);
        row.setIncomplete(true);

        states.recordChannelUpdate(user, "Chat", "509658", "Just Chatting", false);

        assertThat(row.getGameName()).isEqualTo("Just Chatting");
        assertThat(row.isCustom()).isFalse();
        assertThat(row.isTw()).isFalse();
        assertThat(row.isMature()).isFalse();
        assertThat(row.getTitle()).isEqualTo("Chat");
    }

    @Test
    void recordChannelUpdate_onTheSameCategory_keepsThemAndTheGame() {
        row.setCustom(true);

        states.recordChannelUpdate(user, "Other title", "33214", "Factorio (Twitch)", true);

        assertThat(row.getGameName()).isEqualTo("Factorio");
        assertThat(row.isCustom()).isTrue();
        assertThat(row.getTitle()).isEqualTo("Other title");
    }

    @Test
    void notLive_recordsNothing_andClearDeletesTheRow() {
        when(streamStateService.isLive(user)).thenReturn(false);

        states.recordChannelUpdate(user, "t", "1", "c", false);
        verify(repository, never()).save(any());

        states.clear(user);
        verify(repository).deleteById(user.getId());
    }
}
