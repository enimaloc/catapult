package fr.enimaloc.catapult.service.experiment.observation;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.Experiment;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservation;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import fr.enimaloc.catapult.domain.experiment.ExperimentVariant;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.experiment.ExperimentObservationRepository;
import fr.enimaloc.catapult.service.debug.DebugMemberRegistry;
import fr.enimaloc.catapult.service.experiment.ExperimentAdminService;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ExperimentObservationServiceTest {

    private static final String XBOX = "xbox.realtime-presence";
    private static final String OTHER = "other.experiment";
    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");

    private final ExperimentObservationRepository observations = mock(ExperimentObservationRepository.class);
    private final ExperimentService experiments = mock(ExperimentService.class);
    private final ExperimentAdminService admin = mock(ExperimentAdminService.class);
    private final DebugMemberRegistry debug = mock(DebugMemberRegistry.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final List<ExperimentObservation> stored = new ArrayList<>();

    private final UserAccount member = new UserAccount();
    private Experiment xbox;
    private Experiment other;
    private Set<String> xboxConflicts = Set.of();
    private Set<String> otherConflicts = Set.of();
    private Optional<String> xboxValidation = Optional.empty();
    private ExperimentObservationService service;

    @BeforeEach
    void setUp() {
        member.setId(UUID.randomUUID());
        xbox = experiment(XBOX, "control", "enabled", "richpresence", "friend", "peoplehub");
        other = experiment(OTHER, "a", "b");
        when(users.findById(member.getId())).thenReturn(Optional.of(member));
        when(debug.modeOf(member.getId())).thenReturn(Optional.of(new DebugMemberRegistry.DebugMode(member.getId(), false)));
        when(experiments.getExperiment(XBOX)).thenReturn(Optional.of(xbox));
        when(experiments.getExperiment(OTHER)).thenReturn(Optional.of(other));
        when(experiments.getVariantKey(member, XBOX)).thenReturn(Optional.of("enabled"));
        when(experiments.getVariantKey(member, OTHER)).thenReturn(Optional.of("a"));
        when(observations.findByUserIdAndStoppedAtIsNull(member.getId())).thenAnswer(i -> active());
        when(observations.findByUserIdAndExperimentKeyAndStoppedAtIsNull(any(), any())).thenAnswer(i ->
                active().stream().filter(o -> o.getExperimentKey().equals(i.getArgument(1))).toList());
        when(observations.save(any())).thenAnswer(i -> {
            ExperimentObservation o = i.getArgument(0);
            if (o.getId() == null) {
                o.setId(UUID.randomUUID());
                stored.add(o);
            }
            return o;
        });
        when(observations.findById(any())).thenAnswer(i ->
                stored.stream().filter(o -> o.getId().equals(i.getArgument(0))).findFirst());
        service = new ExperimentObservationService(observations, catalogue(), experiments, admin, debug, users,
                Clock.fixed(NOW, ZoneOffset.UTC), 3);
    }

    private List<ExperimentObservation> active() {
        return stored.stream().filter(o -> o.getStoppedAt() == null).toList();
    }

    private ObservableExperiments catalogue() {
        return new ObservableExperiments(List.of(
                stub(XBOX, () -> xboxConflicts, () -> xboxValidation),
                stub(OTHER, () -> otherConflicts, Optional::empty)));
    }

    private static ObservableExperiment stub(String key, java.util.function.Supplier<Set<String>> conflicts,
                                             java.util.function.Supplier<Optional<String>> validation) {
        return new ObservableExperiment() {
            @Override public String experimentKey() { return key; }
            @Override public List<MetricDefinition> metrics() { return List.of(); }
            @Override public Set<String> conflictsWith() { return conflicts.get(); }
            @Override public Optional<String> validate(UserAccount m, String v) { return validation.get(); }
            @Override public void start(UserAccount m, ObservedVariant v, ObservationSink s) { }
            @Override public void stop(UUID userId, String variantKey) { }
            @Override public Map<String, Map<String, Double>> compare(List<ExperimentObservationSample> s) {
                return Map.of();
            }
        };
    }

    private static Experiment experiment(String key, String... variantKeys) {
        Experiment e = new Experiment();
        e.setId(UUID.randomUUID());
        e.setKey(key);
        e.setStatus(Experiment.Status.ACTIVE);
        for (String v : variantKeys) {
            ExperimentVariant variant = new ExperimentVariant();
            variant.setId(UUID.randomUUID());
            variant.setKey(v);
            variant.setExperiment(e);
            e.getVariants().add(variant);
        }
        return e;
    }

    private void assertRefused(String experiment, String variant, String reason) {
        assertThatThrownBy(() -> service.add(member.getId(), experiment, variant))
                .isInstanceOf(ObservationRefusedException.class)
                .extracting(e -> ((ObservationRefusedException) e).reason())
                .isEqualTo(reason);
    }

    @Test
    void addsWhenEverythingHolds() {
        ExperimentObservation added = service.add(member.getId(), XBOX, "friend");

        assertThat(added.getUserId()).isEqualTo(member.getId());
        assertThat(added.getExperimentKey()).isEqualTo(XBOX);
        assertThat(added.getVariantKey()).isEqualTo("friend");
        assertThat(added.getStartedAt()).isEqualTo(NOW);
        assertThat(added.getStoppedAt()).isNull();
        assertThat(service.active(member.getId())).containsExactly(added);
    }

    @Test
    void addingTheSameVariantTwice_keepsTheRunningObservation() {
        ExperimentObservation first = service.add(member.getId(), XBOX, "friend");

        assertThat(service.add(member.getId(), XBOX, "friend")).isSameAs(first);
        assertThat(stored).hasSize(1);
    }

    @Test
    void refusesAnExperimentThatIsNotActive() {
        xbox.setStatus(Experiment.Status.DRAFT);
        assertRefused(XBOX, "friend", "observation.refused.not-active");
    }

    @Test
    void refusesAMissingExperimentAsNotActive() {
        when(experiments.getExperiment("missing")).thenReturn(Optional.empty());
        assertRefused("missing", "friend", "observation.refused.not-active");
    }

    @Test
    void refusesAMemberOutOfDebugMode() {
        when(debug.modeOf(member.getId())).thenReturn(Optional.empty());
        assertRefused(XBOX, "friend", "observation.refused.not-debug");
    }

    @Test
    void refusesAnExperimentWithoutAdapter() {
        Experiment gate = experiment("webhooks", "off", "on");
        when(experiments.getExperiment("webhooks")).thenReturn(Optional.of(gate));
        assertRefused("webhooks", "on", "observation.refused.no-adapter");
    }

    @Test
    void refusesAnUnknownVariant() {
        assertRefused(XBOX, "nope", "observation.refused.unknown-variant");
    }

    @Test
    void refusesTheEffectiveVariant() {
        assertRefused(XBOX, "enabled", "observation.refused.effective");
    }

    @Test
    void conflictIsCheckedBothWays() {
        xboxConflicts = Set.of(OTHER);
        service.add(member.getId(), OTHER, "b");
        assertRefused(XBOX, "friend", "observation.refused.conflict");

        stored.clear();
        xboxConflicts = Set.of();
        otherConflicts = Set.of(XBOX);
        service.add(member.getId(), OTHER, "b");
        assertRefused(XBOX, "friend", "observation.refused.conflict");
    }

    @Test
    void limitCountsOnlyActiveObservations() {
        service.add(member.getId(), XBOX, "friend");
        service.add(member.getId(), XBOX, "peoplehub");
        service.add(member.getId(), OTHER, "b");
        assertRefused(XBOX, "richpresence", "observation.refused.limit");

        service.remove(member.getId(), XBOX, "peoplehub");
        assertThat(service.add(member.getId(), XBOX, "richpresence").getVariantKey()).isEqualTo("richpresence");
    }

    @Test
    void refusesWithTheAdaptersOwnReason() {
        xboxValidation = Optional.of("observation.refused.xbox.no-friend-account");
        assertRefused(XBOX, "friend", "observation.refused.xbox.no-friend-account");
    }

    @Test
    void removeStopsTheObservation() {
        ExperimentObservation o = service.add(member.getId(), XBOX, "friend");

        service.remove(member.getId(), XBOX, "friend");

        assertThat(o.getStoppedAt()).isEqualTo(NOW);
        assertThat(service.active(member.getId())).isEmpty();
    }

    @Test
    void suspendThenResume() {
        ExperimentObservation o = service.add(member.getId(), XBOX, "friend");

        service.suspend(o.getId(), "xbox.rate-limited");
        assertThat(o.getSuspendedReason()).isEqualTo("xbox.rate-limited");
        assertThat(o.getStoppedAt()).isNull();

        service.resume(member.getId(), XBOX, "friend");
        assertThat(o.getSuspendedReason()).isNull();
    }

    @Test
    void forcingTheObservedVariant_stopsItsObservation() {
        ExperimentObservation friend = service.add(member.getId(), XBOX, "friend");
        ExperimentObservation peoplehub = service.add(member.getId(), XBOX, "peoplehub");
        ExperimentVariant friendVariant = xbox.getVariants().stream()
                .filter(v -> v.getKey().equals("friend")).findFirst().orElseThrow();
        when(admin.forceVariantFor(xbox.getId(), member.getId(), friendVariant.getId())).thenReturn(friendVariant);

        service.setEffective(member.getId(), XBOX, friendVariant.getId());

        verify(admin).forceVariantFor(xbox.getId(), member.getId(), friendVariant.getId());
        assertThat(friend.getStoppedAt()).isEqualTo(NOW);
        assertThat(peoplehub.getStoppedAt()).isNull();
    }
}
