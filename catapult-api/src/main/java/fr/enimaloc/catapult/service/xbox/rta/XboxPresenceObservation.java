package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.service.experiment.observation.MetricDefinition;
import fr.enimaloc.catapult.service.experiment.observation.ObservableExperiment;
import fr.enimaloc.catapult.service.experiment.observation.ObservationSink;
import fr.enimaloc.catapult.service.experiment.observation.ObservedVariant;
import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import fr.enimaloc.catapult.simulation.xbox.XboxComparisonReport;
import fr.enimaloc.catapult.simulation.xbox.XboxComparisonSamples;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static fr.enimaloc.catapult.service.experiment.observation.MetricDefinition.Aggregation.AVERAGE;
import static fr.enimaloc.catapult.service.experiment.observation.MetricDefinition.Aggregation.SUM;

/**
 * Observes the Xbox presence variants ({@value XboxRealtimeGate#EXPERIMENT_KEY}) on a member in debug mode. Each
 * variant run here, the effective one included, reads the presence as that variant would, with flows and a
 * {@link XboxPresenceState} of its own: its own socket ({@code /devices}, and {@code /richpresence} for
 * {@link XboxPresenceVariant#RICHPRESENCE}), the friend observation socket for {@link XboxPresenceVariant#FRIEND},
 * peoplehub for {@link XboxPresenceVariant#PEOPLEHUB}. The member's real state, which the detection reads, is never
 * read nor written: running the effective variant here too keeps every variant sampled the same way, at the same
 * moments. Every variant is sampled at the same interval; the comparison times each change against the first variant
 * that saw it ({@link XboxComparisonReport}).
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty("xbox.enabled")
public class XboxPresenceObservation implements ObservableExperiment {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final List<MetricDefinition> METRICS = List.of(
        new MetricDefinition("start-lag", "admin.observations.metric.start-lag", "s", AVERAGE, true),
        new MetricDefinition("end-lag", "admin.observations.metric.end-lag", "s", AVERAGE, true),
        new MetricDefinition("flaps", "admin.observations.metric.flaps", "", SUM, true),
        new MetricDefinition("overhang", "admin.observations.metric.overhang", "s", SUM, true),
        new MetricDefinition("unavailable", "admin.observations.metric.unavailable", "", SUM, true));

    /** As the member's own socket: a lost observation socket waits 30 s, doubling up to 15 min, before it reopens. */
    static final Duration FIRST_BACKOFF = Duration.ofSeconds(30);
    static final Duration MAX_BACKOFF = Duration.ofMinutes(15);
    /** Refused subscriptions in a row after which the variant is suspended: its session is refused for RTA. */
    static final int MAX_REFUSALS = 3;

    private record Key(UUID userId, String variantKey) {}

    /** One variant running for one member; touched by the sampling thread and the reconcile, so synchronized. */
    private static final class Run {
        final UserAccount member;
        final String variantKey;
        final XboxPresenceVariant variant;
        final boolean effective;
        final ObservationSink sink;
        /** Null for {@link XboxPresenceVariant#CONTROL}, which has no socket. */
        final XboxPresenceState state;
        XboxRtaConnection connection;
        boolean friendFollowed;
        boolean stopped;
        /** When a closed socket may be opened again; null while none closed. */
        java.time.Instant reopenAt;
        Duration backoff = FIRST_BACKOFF;
        /** Closes in a row on a refused subscription; reset once the socket is healthy. */
        int refusals;
        boolean refusalReported;

        Run(UserAccount member, ObservedVariant observed, ObservationSink sink, Clock clock) {
            this.member = member;
            this.variantKey = observed.variantKey();
            this.variant = XboxPresenceVariant.ofKey(observed.variantKey());
            this.effective = observed.effective();
            this.sink = sink;
            this.state = variant == XboxPresenceVariant.CONTROL ? null : new XboxPresenceState(clock);
        }
    }

    /** What one sample saw; {@code failure} tells why there is nothing when the read failed. */
    private record Seen(List<XboxActiveTitle> titles, String source, boolean available,
                        XboxPresenceReader.Read failure) {}

    private final XboxRealtimePresence realtime;
    private final XboxUserTokenService tokens;
    private final XboxPresenceReader reader;
    private final XboxFriendObservation friend;
    private final OAuthTokenRepository oauth;
    private final Clock clock;
    private final Map<Key, Run> runs = new ConcurrentHashMap<>();
    private ScheduledExecutorService sampler;

    @Autowired
    public XboxPresenceObservation(XboxRealtimePresence realtime, XboxUserTokenService tokens,
                                   XboxPresenceReader reader, XboxFriendObservation friend,
                                   OAuthTokenRepository oauth,
                                   @Value("${app.experiment.observation.xbox.sample-ms:10000}") long sampleMs) {
        this(realtime, tokens, reader, friend, oauth, Clock.systemUTC());
        sampler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread thread = new Thread(r, "xbox-observation-sampler");
            thread.setDaemon(true);
            return thread;
        });
        sampler.scheduleWithFixedDelay(this::sampleAll, sampleMs, sampleMs, TimeUnit.MILLISECONDS);
    }

    XboxPresenceObservation(XboxRealtimePresence realtime, XboxUserTokenService tokens, XboxPresenceReader reader,
                            XboxFriendObservation friend, OAuthTokenRepository oauth, Clock clock) {
        this.realtime = realtime;
        this.tokens = tokens;
        this.reader = reader;
        this.friend = friend;
        this.oauth = oauth;
        this.clock = clock;
    }

    @Override
    public String experimentKey() {
        return XboxRealtimeGate.EXPERIMENT_KEY;
    }

    @Override
    public List<MetricDefinition> metrics() {
        return METRICS;
    }

    @Override
    public Optional<String> validate(UserAccount member, String variantKey) {
        if (oauth.findByUserAndProvider(member, OAuthToken.Provider.XBOX).isEmpty()) {
            return Optional.of("observation.refused.xbox.no-link");
        }
        if (XboxPresenceVariant.ofKey(variantKey) == XboxPresenceVariant.FRIEND && !realtime.friendAccountConfigured()) {
            return Optional.of("observation.refused.xbox.no-friend-account");
        }
        return Optional.empty();
    }

    @Override
    public void start(UserAccount member, ObservedVariant variant, ObservationSink sink) {
        Key key = new Key(member.getId(), variant.variantKey());
        stop(key.userId(), key.variantKey());
        Run run = new Run(member, variant, sink, clock);
        // opened before the sampler can see it: a tick in between would open a second socket
        synchronized (run) {
            try {
                open(run);
            } catch (RuntimeException e) {
                close(run);
                throw e;
            }
        }
        runs.put(key, run);
    }

    @Override
    public void stop(UUID userId, String variantKey) {
        Run run = runs.remove(new Key(userId, variantKey));
        if (run == null) return;
        synchronized (run) {
            close(run);
        }
    }

    private void close(Run run) {
        run.stopped = true;
        if (run.connection != null) {
            run.connection.close();
            run.connection = null;
        }
        if (run.friendFollowed) {
            friend.unfollow(run.member.getId());
            run.friendFollowed = false;
        }
    }

    /** Opens the variant's socket (none for control), and follows the member on the friend observation socket. */
    private void open(Run run) {
        if (run.state == null || run.stopped) return;
        Optional<XboxUserTokenService.XstsSession> session = tokens.getToken(run.member);
        if (session.isEmpty()) return;
        XboxRtaConnection[] self = new XboxRtaConnection[1];
        XboxRtaConnection connection = realtime.observationConnection(run.state,
            cause -> onClosed(run, self[0], cause), tap(run), run.variant == XboxPresenceVariant.RICHPRESENCE);
        self[0] = connection;
        run.connection = connection;
        connection.start(session.get());
        if (run.variant == XboxPresenceVariant.FRIEND && !run.friendFollowed) {
            friend.follow(run.member.getId(), session.get().xuid(), run.state);
            run.friendFollowed = true;
        }
    }

    private void onClosed(Run run, XboxRtaConnection connection, XboxRtaConnection.CloseCause cause) {
        realtime.recordObservedClose(run.member.getId(), run.variantKey, cause.name());
        synchronized (run) {
            if (run.connection != connection) return;
            // opened again at a later sample, once its backoff is over
            run.connection = null;
            run.reopenAt = clock.instant().plus(run.backoff);
            Duration doubled = run.backoff.multipliedBy(2);
            run.backoff = doubled.compareTo(MAX_BACKOFF) > 0 ? MAX_BACKOFF : doubled;
            if (cause == XboxRtaConnection.CloseCause.ACK_ERROR) run.refusals++;
        }
    }

    private XboxRtaConnection.FrameTap tap(Run run) {
        UUID userId = run.member.getId();
        return new XboxRtaConnection.FrameTap() {
            @Override
            public void sent(String text) {
                realtime.recordObservedFrame(userId, run.variantKey, true, text);
            }

            @Override
            public void received(String text) {
                realtime.recordObservedFrame(userId, run.variantKey, false, text);
            }
        };
    }

    /** Samples every running variant once; the sampling thread's tick. */
    void sampleAll() {
        for (Run run : List.copyOf(runs.values())) {
            try {
                synchronized (run) {
                    if (!run.stopped) sample(run);
                }
            } catch (RuntimeException e) {
                log.warn("Xbox observation sample of variant {} for member {} failed: {}",
                    run.variantKey, run.member.getId(), e.toString());
            }
        }
    }

    private void sample(Run run) {
        if (run.state != null && run.state.healthy()) {
            run.backoff = FIRST_BACKOFF;
            run.refusals = 0;
        }
        if (run.refusals >= MAX_REFUSALS) {
            if (!run.refusalReported) {
                run.refusalReported = true;
                run.sink.suspend("xbox.rta-refused");
            }
        } else if (run.state != null && run.connection == null
                && (run.reopenAt == null || !clock.instant().isBefore(run.reopenAt))) {
            open(run);
        }
        Optional<XboxUserTokenService.XstsSession> session = tokens.getToken(run.member);
        Seen seen = session.isEmpty()
            ? new Seen(List.of(), "unavailable", false, new XboxPresenceReader.Read.Unavailable())
            : see(run, session.get());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("titleIds", seen.titles().stream().map(XboxActiveTitle::titleId).toList());
        payload.put("source", seen.available() ? seen.source() : "unavailable");
        payload.put("available", seen.available());
        run.sink.sample(JSON.writeValueAsString(payload));
        // the effective variant's sink suspends its whole observation: its shadow must not cost the live its calls
        switch (seen.failure()) {
            case XboxPresenceReader.Read.RateLimited r -> run.sink.suspend("xbox.rate-limited");
            case XboxPresenceReader.Read.Refused r -> run.sink.suspend("xbox.auth");
            case null, default -> { }
        }
    }

    /** What the variant sees now, as the getter would read it, from the observation's own state. */
    private Seen see(Run run, XboxUserTokenService.XstsSession session) {
        XboxPresenceState state = run.state;
        if (state != null) {
            Optional<List<XboxActiveTitle>> clean = state.cleanPresence();
            if (clean.isPresent()) {
                return new Seen(clean.get(), "rest".equals(state.origin()) ? "rta-cache" : state.origin(), true, null);
            }
            Optional<List<XboxActiveTitle>> expired = state.expiredPresence();
            if (expired.isPresent()) {
                long generation = state.generation();
                XboxPresenceReader.Read read = reader.read(run.member, session, run.variant);
                String source = restSource("rest-expired", run.variant);
                if (read instanceof XboxPresenceReader.Read.Titles titles) {
                    if (!titles.titles().isEmpty()) {
                        state.storeIfUnchanged(generation, titles.titles());
                        return new Seen(titles.titles(), source, true, null);
                    }
                    state.confirmUnchanged(generation);
                    return new Seen(expired.get(), source, true, null);
                }
                // as the getter: only an RTA event may end a game, a failed read keeps it
                return new Seen(expired.get(), source, true, read);
            }
        }
        String source = state == null || !state.healthy() ? "rest-no-rta" : "rest";
        long generation = state == null ? 0 : state.generation();
        XboxPresenceReader.Read read = reader.read(run.member, session, run.variant);
        if (read instanceof XboxPresenceReader.Read.Titles titles) {
            if (state != null) state.storeIfUnchanged(generation, titles.titles());
            return new Seen(titles.titles(), restSource(source, run.variant), true, null);
        }
        return new Seen(List.of(), "unavailable", false, read);
    }

    private static String restSource(String source, XboxPresenceVariant variant) {
        return variant == XboxPresenceVariant.PEOPLEHUB ? source.replaceFirst("^rest", "rest-peoplehub") : source;
    }

    @Override
    public Map<String, Map<String, Double>> compare(List<ExperimentObservationSample> samples) {
        List<XboxComparisonSamples.Sample> read = new ArrayList<>();
        for (ExperimentObservationSample sample : samples) {
            JsonNode payload = JSON.readTree(sample.getPayload());
            boolean available = payload.path("available").asBoolean(false);
            JsonNode ids = payload.path("titleIds");
            String gameId = ids.isArray() && !ids.isEmpty() ? ids.get(0).asString() : null;
            read.add(new XboxComparisonSamples.Sample(sample.getAt(), sample.getUserId(), sample.getVariantKey(),
                gameId, null, available ? payload.path("source").asString("unknown") : "unavailable"));
        }
        XboxComparisonReport.Report report = XboxComparisonReport.of(read, null);
        Map<String, Map<String, Double>> values = new LinkedHashMap<>();
        report.byVariant().forEach((variant, stats) -> {
            Map<String, Double> own = new LinkedHashMap<>();
            average(report, variant, Set.of("start", "switch")).ifPresent(v -> own.put("start-lag", v));
            average(report, variant, Set.of("end")).ifPresent(v -> own.put("end-lag", v));
            own.put("flaps", (double) stats.flaps());
            own.put("overhang", (double) stats.overhangSeconds());
            own.put("unavailable", (double) stats.unavailable());
            values.put(variant, own);
        });
        return values;
    }

    /** The variant's average lag over the changes of these kinds it saw in time; empty when it saw none. */
    private static OptionalDouble average(XboxComparisonReport.Report report, String variant, Set<String> kinds) {
        return report.transitions().stream()
            .filter(t -> kinds.contains(t.kind()))
            .map(t -> t.lagSecondsByVariant().get(variant))
            .filter(java.util.Objects::nonNull)
            .mapToLong(Long::longValue)
            .average();
    }

    @PreDestroy
    void shutdown() {
        if (sampler != null) sampler.shutdownNow();
        List.copyOf(runs.keySet()).forEach(key -> stop(key.userId(), key.variantKey()));
    }
}
