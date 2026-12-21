package fr.enimaloc.catapult.service.experiment.observation;

import fr.enimaloc.catapult.common.dto.admin.MemberObservationsDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.Experiment;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservation;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** What the admin's Member debug tab shows of a member's observed experiments. */
@Service
public class MemberObservationAdmin {

    /** The comparison window when nothing is observed and the admin chose none. */
    static final Duration DEFAULT_WINDOW = Duration.ofDays(1);

    private final ExperimentObservationService service;
    private final ObservationComparison comparison;
    private final ObservableExperiments adapters;
    private final ExperimentService experiments;
    private final UserAccountRepository users;
    private final Clock clock;

    @Autowired
    public MemberObservationAdmin(ExperimentObservationService service, ObservationComparison comparison,
                                  ObservableExperiments adapters, ExperimentService experiments,
                                  UserAccountRepository users) {
        this(service, comparison, adapters, experiments, users, Clock.systemUTC());
    }

    MemberObservationAdmin(ExperimentObservationService service, ObservationComparison comparison,
                           ObservableExperiments adapters, ExperimentService experiments,
                           UserAccountRepository users, Clock clock) {
        this.service = service;
        this.comparison = comparison;
        this.adapters = adapters;
        this.experiments = experiments;
        this.users = users;
        this.clock = clock;
    }

    /**
     * Every observable experiment that exists, for this member. The comparison window is {@code from}..{@code to}
     * when given, else from the start of the oldest running observation, at most a day back, to now.
     */
    @Transactional
    public MemberObservationsDto observations(UUID userId, Instant from, Instant to) {
        UserAccount member = users.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
        List<ExperimentObservation> active = service.active(userId);
        List<MemberObservationsDto.ExperimentEntry> entries = new ArrayList<>();
        for (ObservableExperiment adapter : adapters.all()) {
            Optional<Experiment> experiment = experiments.getExperiment(adapter.experimentKey());
            if (experiment.isEmpty()) continue;
            entries.add(entry(member, experiment.get(), active, from, to));
        }
        return new MemberObservationsDto(entries);
    }

    private MemberObservationsDto.ExperimentEntry entry(UserAccount member, Experiment experiment,
                                                        List<ExperimentObservation> active, Instant from,
                                                        Instant to) {
        String key = experiment.getKey();
        String effective = experiments.getVariantKey(member, key).orElse(null);
        Map<String, ExperimentObservation> observed = active.stream()
                .filter(o -> o.getExperimentKey().equals(key))
                .collect(Collectors.toMap(ExperimentObservation::getVariantKey, Function.identity(), (a, b) -> a));
        List<MemberObservationsDto.VariantEntry> variants = experiment.getVariants().stream()
                .map(v -> {
                    ExperimentObservation o = observed.get(v.getKey());
                    return new MemberObservationsDto.VariantEntry(v.getKey(), v.getId(),
                            v.getKey().equals(effective), o != null, o == null ? null : o.getSuspendedReason());
                })
                .toList();

        Instant end = to != null ? to : clock.instant();
        // at most the last day by default: a long observation would read every sample at each page load
        Instant floor = end.minus(DEFAULT_WINDOW);
        Instant start = from != null ? from : observed.values().stream()
                .map(ExperimentObservation::getStartedAt)
                .min(Comparator.naturalOrder())
                .filter(floor::isBefore)
                .orElse(floor);
        return new MemberObservationsDto.ExperimentEntry(key, experiment.getStatus().name(), effective, variants,
                dto(comparison.compare(member.getId(), key, start, end)));
    }

    private static MemberObservationsDto.ComparisonDto dto(ObservationComparison.ComparisonView view) {
        return new MemberObservationsDto.ComparisonDto(
                view.metrics().stream()
                        .map(m -> new MemberObservationsDto.MetricDto(m.key(), m.labelKey(), m.unit(),
                                m.aggregation().name(), m.lowerIsBetter()))
                        .toList(),
                view.rows().stream()
                        .map(r -> new MemberObservationsDto.RowDto(r.variantKey(), r.effective(), r.values(),
                                r.best()))
                        .toList(),
                view.failure());
    }
}
