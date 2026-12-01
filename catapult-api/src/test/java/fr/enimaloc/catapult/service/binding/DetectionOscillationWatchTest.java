package fr.enimaloc.catapult.service.binding;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.debug.MemberDebugSession;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.debug.MemberDebugService;
import fr.enimaloc.catapult.site.SiteRoles;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DetectionOscillationWatchTest {

    private static final Optional<DetectedGame> DEADLOCK =
        Optional.of(new DetectedGame("1422450", GameBinding.SourceType.STEAM, "Deadlock"));
    private static final Instant T0 = Instant.parse("2026-11-29T21:22:30Z");

    private final MockEnvironment env = new MockEnvironment();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final MemberDebugService debug = mock(MemberDebugService.class);
    private DetectionOscillationWatch watch;
    private UserAccount raoul;

    @BeforeEach
    void setUp() {
        watch = new DetectionOscillationWatch(env, registry, debug, SiteRoles.active());
        raoul = new UserAccount();
        raoul.setId(UUID.randomUUID());
        raoul.setTwitchUsername("raoul_f0");
        when(debug.enableAutomatically(any())).thenReturn(Optional.of(new MemberDebugSession()));
        when(debug.automaticSessions()).thenReturn(List.of());
    }

    /** The 2026-11-29 pattern: Deadlock in one 30 s poll out of six, for {@code minutes} minutes. */
    private void deadlockBlinking(int minutes) {
        for (int i = 0; i < minutes * 2; i++) {
            watch.observe(raoul, i % 6 == 0 ? DEADLOCK : Optional.empty(), T0.plusSeconds(30L * i));
        }
    }

    private double episodes() {
        Counter counter = registry.find("catapult.detection.oscillations").tag("channel", "raoul_f0").counter();
        return counter == null ? 0 : counter.count();
    }

    @Test
    void aBlinkingGame_startsOneEpisode_andRecordsTheMember() {
        deadlockBlinking(60);

        assertThat(episodes()).isEqualTo(1);
        verify(debug, times(1)).enableAutomatically(raoul.getId());
    }

    @Test
    void anOscillatingDetection_isHeld_untilStableForFiveMinutes() {
        deadlockBlinking(30);
        // last change: Deadlock gone again at poll 55; the answer then stays "nothing"
        Instant lastChange = T0.plusSeconds(30L * 55);

        for (int i = 5; i < 10; i++) {
            assertThat(watch.observe(raoul, Optional.empty(), lastChange.plusSeconds(30L * i))).isTrue();
        }
        assertThat(watch.observe(raoul, Optional.empty(), lastChange.plusSeconds(300))).isFalse();
    }

    @Test
    void aStableDetection_isNeverHeld() {
        assertThat(watch.observe(raoul, DEADLOCK, T0)).isFalse();
        assertThat(watch.observe(raoul, Optional.empty(), T0.plusSeconds(30))).isFalse();
    }

    @Test
    void aStableSession_withAFewGameChanges_isNotAnOscillation() {
        Optional<DetectedGame> other = Optional.of(new DetectedGame("2567870", GameBinding.SourceType.STEAM, "X"));
        List<Optional<DetectedGame>> answers = List.of(Optional.empty(), DEADLOCK, DEADLOCK, Optional.empty(),
            other, other, other, Optional.empty(), DEADLOCK, DEADLOCK);
        for (int i = 0; i < answers.size(); i++) {
            watch.observe(raoul, answers.get(i), T0.plusSeconds(60L * i));
        }

        assertThat(episodes()).isZero();
        verify(debug, never()).enableAutomatically(any());
    }

    @Test
    void theRecording_stopsAfterTheEpisode_notWhileItLasts() {
        deadlockBlinking(60);
        Instant lastCycle = T0.plusSeconds(30L * 119);

        watch.stopFinishedRecordings(lastCycle.plusSeconds(60));
        verify(debug, never()).disableAutomatic(any());

        // stable from here: the window empties after 20 min, the recording ends 30 min after the last change
        for (int i = 1; i <= 120; i++) {
            watch.observe(raoul, Optional.empty(), lastCycle.plusSeconds(30L * i));
        }
        watch.stopFinishedRecordings(lastCycle.plusSeconds(3600));

        verify(debug).disableAutomatic(raoul.getId());
    }

    @Test
    void theRecording_isCappedEvenIfTheOscillationGoesOn() {
        deadlockBlinking(240);

        watch.stopFinishedRecordings(T0.plusSeconds(30L * 479));

        verify(debug).disableAutomatic(raoul.getId());
        assertThat(episodes()).isEqualTo(1);
    }

    @Test
    void anAdminsDebugMode_isNotTouched() {
        when(debug.enableAutomatically(any())).thenReturn(Optional.empty());

        deadlockBlinking(60);
        watch.stopFinishedRecordings(T0.plusSeconds(7200));

        assertThat(episodes()).isEqualTo(1);
        verify(debug, never()).disableAutomatic(any());
    }

    @Test
    void aLeftoverAutomaticRecording_isStoppedOnceOlderThanTheMaximum() {
        MemberDebugSession leftover = new MemberDebugSession();
        leftover.setUserId(UUID.randomUUID());
        leftover.setActive(true);
        leftover.setEnabledAt(T0);
        when(debug.automaticSessions()).thenReturn(List.of(leftover));

        watch.stopFinishedRecordings(T0.plusSeconds(60 * 60));
        verify(debug, never()).disableAutomatic(any());

        watch.stopFinishedRecordings(T0.plusSeconds(121 * 60));
        verify(debug).disableAutomatic(leftover.getUserId());
    }

    @Test
    void aStandbySite_stopsNothing() {
        watch = new DetectionOscillationWatch(env, registry, debug, SiteRoles.standby());
        deadlockBlinking(60);

        watch.stopFinishedRecordings(T0.plusSeconds(7200));

        verify(debug, never()).disableAutomatic(any());
    }
}
