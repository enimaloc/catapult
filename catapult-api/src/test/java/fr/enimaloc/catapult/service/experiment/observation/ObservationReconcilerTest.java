package fr.enimaloc.catapult.service.experiment.observation;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.Experiment;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservation;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentObservationRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentObservationSampleRepository;
import fr.enimaloc.catapult.service.debug.DebugMemberRegistry;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import fr.enimaloc.catapult.site.SiteRole;
import fr.enimaloc.catapult.site.SiteRoleChangedEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ObservationReconcilerTest {

    private static final String XBOX = "xbox.realtime-presence";
    private static final String OTHER = "other.experiment";
    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

    private final ExperimentObservationRepository observations = mock(ExperimentObservationRepository.class);
    private final ExperimentObservationSampleRepository samples = mock(ExperimentObservationSampleRepository.class);
    private final ExperimentObservationService service = mock(ExperimentObservationService.class);
    private final ExperimentService experiments = mock(ExperimentService.class);
    private final DebugMemberRegistry debug = mock(DebugMemberRegistry.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final SiteRole siteRole = mock(SiteRole.class);
    private final List<ExperimentObservation> active = new ArrayList<>();
    private final Recording xbox = new Recording(XBOX);
    private final Recording other = new Recording(OTHER);
    private final UserAccount member = new UserAccount();
    private final Experiment xboxExperiment = experiment(XBOX);
    private final Experiment otherExperiment = experiment(OTHER);
    private ObservationReconciler reconciler;

    /** An adapter that records what it was asked to run, and keeps the sinks it was given. */
    static class Recording implements ObservableExperiment {
        final String key;
        final List<String> started = new ArrayList<>();
        final List<String> stopped = new ArrayList<>();
        final Map<String, ObservationSink> sinks = new HashMap<>();
        boolean failOnStart;

        Recording(String key) { this.key = key; }

        @Override public String experimentKey() { return key; }
        @Override public List<MetricDefinition> metrics() { return List.of(); }
        @Override public void start(UserAccount m, ObservedVariant v, ObservationSink sink) {
            if (failOnStart) throw new IllegalStateException("boom");
            started.add(v.variantKey() + (v.effective() ? "*" : ""));
            sinks.put(v.variantKey(), sink);
        }
        @Override public void stop(UUID userId, String variantKey) { stopped.add(variantKey); }
        @Override public Map<String, Map<String, Double>> compare(List<ExperimentObservationSample> s) {
            return Map.of();
        }
    }

    private static Experiment experiment(String key) {
        Experiment e = new Experiment();
        e.setId(UUID.randomUUID());
        e.setKey(key);
        e.setStatus(Experiment.Status.ACTIVE);
        return e;
    }

    @BeforeEach
    void setUp() {
        member.setId(UUID.randomUUID());
        when(siteRole.isActive()).thenReturn(true);
        when(observations.findByStoppedAtIsNull()).thenAnswer(i -> List.copyOf(active));
        when(users.findById(member.getId())).thenReturn(Optional.of(member));
        when(debug.modeOf(member.getId())).thenReturn(Optional.of(new DebugMemberRegistry.DebugMode(member.getId(), false)));
        when(experiments.getExperiment(XBOX)).thenReturn(Optional.of(xboxExperiment));
        when(experiments.getExperiment(OTHER)).thenReturn(Optional.of(otherExperiment));
        when(experiments.getVariantKey(member, XBOX)).thenReturn(Optional.of("enabled"));
        when(experiments.getVariantKey(member, OTHER)).thenReturn(Optional.of("a"));
        reconciler = new ObservationReconciler(observations, samples, service, new ObservableExperiments(List.of(xbox, other)),
                experiments, debug, users, siteRole, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private ExperimentObservation observe(String experiment, String variant) {
        ExperimentObservation o = new ExperimentObservation();
        o.setId(UUID.randomUUID());
        o.setUserId(member.getId());
        o.setExperimentKey(experiment);
        o.setVariantKey(variant);
        o.setStartedAt(NOW);
        active.add(o);
        return o;
    }

    @Test
    void passiveInstanceStartsNothing() {
        when(siteRole.isActive()).thenReturn(false);
        observe(XBOX, "friend");

        reconciler.reconcile();

        assertThat(xbox.started).isEmpty();
        verify(service, never()).stop(any());
    }

    @Test
    void startsEffectiveAndObservedOnce() {
        observe(XBOX, "friend");
        observe(XBOX, "peoplehub");

        reconciler.reconcile();
        reconciler.reconcile();

        assertThat(xbox.started).containsExactlyInAnyOrder("enabled*", "friend", "peoplehub");
        assertThat(xbox.stopped).isEmpty();
    }

    @Test
    void roleLoss_stopsEverything() {
        observe(XBOX, "friend");
        reconciler.reconcile();

        reconciler.onSiteRoleChanged(new SiteRoleChangedEvent(this, false));
        when(siteRole.isActive()).thenReturn(false);
        reconciler.reconcile();

        assertThat(xbox.stopped).containsExactlyInAnyOrder("enabled", "friend");
    }

    @Test
    void roleGain_startsAtOnce() {
        when(siteRole.isActive()).thenReturn(false);
        observe(XBOX, "friend");
        reconciler.reconcile();

        when(siteRole.isActive()).thenReturn(true);
        reconciler.onSiteRoleChanged(new SiteRoleChangedEvent(this, true));

        assertThat(xbox.started).containsExactlyInAnyOrder("enabled*", "friend");
    }

    @Test
    void debugEnded_stopsAndMarksStopped() {
        ExperimentObservation friend = observe(XBOX, "friend");
        reconciler.reconcile();

        when(debug.modeOf(member.getId())).thenReturn(Optional.empty());
        reconciler.reconcile();

        verify(service).stop(friend.getId());
        assertThat(xbox.stopped).containsExactlyInAnyOrder("enabled", "friend");
    }

    @Test
    void experimentNoLongerActive_stops() {
        ExperimentObservation friend = observe(XBOX, "friend");
        reconciler.reconcile();

        xboxExperiment.setStatus(Experiment.Status.PAUSED);
        reconciler.reconcile();

        verify(service).stop(friend.getId());
        assertThat(xbox.stopped).containsExactlyInAnyOrder("enabled", "friend");
    }

    @Test
    void observedBecameEffective_stops() {
        ExperimentObservation friend = observe(XBOX, "friend");
        observe(XBOX, "peoplehub");
        reconciler.reconcile();

        when(experiments.getVariantKey(member, XBOX)).thenReturn(Optional.of("friend"));
        reconciler.reconcile();

        verify(service).stop(friend.getId());
        assertThat(xbox.started).contains("friend*");
        assertThat(xbox.stopped).contains("enabled");
    }

    @Test
    void sinkRecordsSamplesWhileInDebug() {
        observe(XBOX, "friend");
        reconciler.reconcile();

        xbox.sinks.get("friend").sample("{\"titleIds\":[1]}");

        ArgumentCaptor<ExperimentObservationSample> saved = ArgumentCaptor.forClass(ExperimentObservationSample.class);
        verify(samples).save(saved.capture());
        assertThat(saved.getValue().getUserId()).isEqualTo(member.getId());
        assertThat(saved.getValue().getExperimentKey()).isEqualTo(XBOX);
        assertThat(saved.getValue().getVariantKey()).isEqualTo("friend");
        assertThat(saved.getValue().getAt()).isEqualTo(NOW);
        assertThat(saved.getValue().getPayload()).isEqualTo("{\"titleIds\":[1]}");
    }

    @Test
    void sinkIgnoresSamplesOnceDebugEnded() {
        observe(XBOX, "friend");
        reconciler.reconcile();

        when(debug.modeOf(member.getId())).thenReturn(Optional.empty());
        xbox.sinks.get("friend").sample("{}");
        xbox.sinks.get("enabled").sample("{}");

        verify(samples, never()).save(any());
    }

    @Test
    void suspend_stopsTheAdapter() {
        ExperimentObservation friend = observe(XBOX, "friend");
        reconciler.reconcile();

        xbox.sinks.get("friend").suspend("xbox.rate-limited");

        verify(service).suspend(friend.getId(), "xbox.rate-limited");
        assertThat(xbox.stopped).containsExactly("friend");
    }

    @Test
    void effectiveSuspend_suspendsEveryObserverOfTheExperiment() {
        ExperimentObservation friend = observe(XBOX, "friend");
        ExperimentObservation peoplehub = observe(XBOX, "peoplehub");
        observe(OTHER, "b");
        reconciler.reconcile();

        // the effective variant's shadow hit a 429: nothing of this experiment may keep calling for the member
        xbox.sinks.get("enabled").suspend("xbox.rate-limited");

        verify(service).suspend(friend.getId(), "xbox.rate-limited");
        verify(service).suspend(peoplehub.getId(), "xbox.rate-limited");
        assertThat(xbox.stopped).containsExactlyInAnyOrder("enabled", "friend", "peoplehub");
        assertThat(other.stopped).isEmpty();
    }

    @Test
    void suspendedObservationIsNotStarted() {
        ExperimentObservation friend = observe(XBOX, "friend");
        friend.setSuspendedReason("xbox.auth");

        reconciler.reconcile();

        assertThat(xbox.started).isEmpty();
        verify(service, never()).stop(any());
    }

    @Test
    void failingAdapter_doesNotStopTheOthers() {
        xbox.failOnStart = true;
        observe(XBOX, "friend");
        observe(OTHER, "b");

        reconciler.reconcile();

        assertThat(other.started).containsExactlyInAnyOrder("a*", "b");
    }
}
