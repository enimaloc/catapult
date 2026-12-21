package fr.enimaloc.catapult.service.experiment.observation;

import fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.Experiment;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservation;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import fr.enimaloc.catapult.domain.experiment.ExperimentVariant;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class MemberObservationAdminTest {

    private static final String XBOX = "xbox.realtime-presence";
    private static final Instant NOW = Instant.parse("2026-12-21T10:00:00Z");
    private static final MetricDefinition LAG =
            new MetricDefinition("start-lag", "m.lag", "s", MetricDefinition.Aggregation.AVERAGE, true);

    private final ExperimentObservationService service = mock(ExperimentObservationService.class);
    private final ObservationComparison comparison = mock(ObservationComparison.class);
    private final ExperimentService experiments = mock(ExperimentService.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final UserAccount member = new UserAccount();
    private final Experiment xbox = new Experiment();
    private MemberObservationAdmin admin;

    @BeforeEach
    void setUp() {
        member.setId(UUID.randomUUID());
        xbox.setKey(XBOX);
        xbox.setStatus(Experiment.Status.ACTIVE);
        for (String key : List.of("control", "enabled", "friend")) {
            ExperimentVariant v = new ExperimentVariant();
            v.setId(UUID.randomUUID());
            v.setKey(key);
            xbox.getVariants().add(v);
        }
        ObservableExperiment adapter = new ObservableExperiment() {
            @Override public String experimentKey() { return XBOX; }
            @Override public List<MetricDefinition> metrics() { return List.of(LAG); }
            @Override public void start(UserAccount m, ObservedVariant v, ObservationSink s) { }
            @Override public void stop(UUID userId, String variantKey) { }
            @Override public Map<String, Map<String, Double>> compare(List<ExperimentObservationSample> s) {
                return Map.of();
            }
        };
        when(users.findById(member.getId())).thenReturn(Optional.of(member));
        when(experiments.getExperiment(XBOX)).thenReturn(Optional.of(xbox));
        when(experiments.getVariantKey(member, XBOX)).thenReturn(Optional.of("enabled"));
        admin = new MemberObservationAdmin(service, comparison, new ObservableExperiments(List.of(adapter)),
                experiments, users, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    @Test
    void listsEachObservableExperimentWithItsVariantsAndComparison() {
        ExperimentObservation friend = new ExperimentObservation();
        friend.setExperimentKey(XBOX);
        friend.setVariantKey("friend");
        friend.setStartedAt(NOW.minusSeconds(3600));
        friend.setSuspendedReason("xbox.rate-limited");
        when(service.active(member.getId())).thenReturn(List.of(friend));
        when(comparison.compare(member.getId(), XBOX, NOW.minusSeconds(3600), NOW)).thenReturn(
                new ObservationComparison.ComparisonView(List.of(LAG), List.of(new ObservationComparison.Row(
                        "friend", false, Map.of("start-lag", 2.0), Set.of("start-lag"))), null));

        MemberObservationsDto dto = admin.observations(member.getId(), null, null);

        assertThat(dto.experiments()).hasSize(1);
        MemberObservationsDto.ExperimentEntry entry = dto.experiments().getFirst();
        assertThat(entry.key()).isEqualTo(XBOX);
        assertThat(entry.status()).isEqualTo("ACTIVE");
        assertThat(entry.effectiveVariant()).isEqualTo("enabled");
        assertThat(entry.variants()).extracting(MemberObservationsDto.VariantEntry::key)
                .containsExactly("control", "enabled", "friend");
        MemberObservationsDto.VariantEntry friendEntry = entry.variants().get(2);
        assertThat(friendEntry.observed()).isTrue();
        assertThat(friendEntry.suspendedReason()).isEqualTo("xbox.rate-limited");
        assertThat(entry.variants().get(1).effective()).isTrue();
        assertThat(entry.comparison().metrics()).singleElement().satisfies(m -> {
            assertThat(m.key()).isEqualTo("start-lag");
            assertThat(m.aggregation()).isEqualTo("AVERAGE");
            assertThat(m.lowerIsBetter()).isTrue();
        });
        assertThat(entry.comparison().rows()).singleElement().satisfies(r ->
                assertThat(r.best()).containsExactly("start-lag"));
    }

    @Test
    void withoutObservationTheWindowIsTheLastDay() {
        when(service.active(member.getId())).thenReturn(List.of());
        when(comparison.compare(any(), any(), any(), any()))
                .thenReturn(new ObservationComparison.ComparisonView(List.of(LAG), List.of(), null));

        admin.observations(member.getId(), null, null);

        verify(comparison).compare(member.getId(), XBOX, NOW.minusSeconds(86400), NOW);
    }

    @Test
    void aLongRunningObservation_isComparedOverTheLastDayOnly() {
        ExperimentObservation old = new ExperimentObservation();
        old.setUserId(member.getId());
        old.setExperimentKey(XBOX);
        old.setVariantKey("friend");
        old.setStartedAt(NOW.minusSeconds(10 * 86400));
        when(service.active(member.getId())).thenReturn(List.of(old));
        when(comparison.compare(any(), any(), any(), any()))
                .thenReturn(new ObservationComparison.ComparisonView(List.of(), List.of(), null));

        admin.observations(member.getId(), null, null);

        verify(comparison).compare(member.getId(), XBOX, NOW.minusSeconds(86400), NOW);
    }

    @Test
    void aChosenWindowIsKept() {
        Instant from = NOW.minusSeconds(60);
        Instant to = NOW.minusSeconds(30);
        when(comparison.compare(any(), any(), any(), any()))
                .thenReturn(new ObservationComparison.ComparisonView(List.of(), List.of(), null));

        admin.observations(member.getId(), from, to);

        verify(comparison).compare(eq(member.getId()), eq(XBOX), eq(from), eq(to));
    }

    @Test
    void anUnknownMember_is404() {
        UUID nobody = UUID.randomUUID();
        when(users.findById(nobody)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> admin.observations(nobody, null, null)).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void anObservableExperimentNotCreatedYet_isLeftOut() {
        when(experiments.getExperiment(XBOX)).thenReturn(Optional.empty());

        assertThat(admin.observations(member.getId(), null, null).experiments()).isEmpty();
    }
}
