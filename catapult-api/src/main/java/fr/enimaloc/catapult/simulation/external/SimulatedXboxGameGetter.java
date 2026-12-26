package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.binding.GetterConfig;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.getter.DetectionTimeoutException;
import fr.enimaloc.catapult.getter.XboxGameGetter;
import fr.enimaloc.catapult.simulation.SimulatedCallRunner;
import fr.enimaloc.catapult.simulation.SimulatedCalls;
import fr.enimaloc.catapult.simulation.SimulationRegistry;
import fr.enimaloc.catapult.simulation.xbox.XboxComparisonSamples;
import fr.enimaloc.catapult.service.xbox.rta.XboxRealtimePresence;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * The Xbox presence in the account's {@code xbox.presence} mode. A subclass only because the detection chain asks
 * for the concrete getter: the superclass's state is never used, every method goes to the real getter bean
 * ({@code REAL}) or to the simulated data. A failure detects nothing, as the real getter does.
 */
@Primary
@Component
@ConditionalOnBooleanProperty(name = {"catapult.simulation.enabled", "xbox.enabled"})
public class SimulatedXboxGameGetter extends XboxGameGetter {

    private final ObjectProvider<XboxGameGetter> real;
    private final SimulatedCallRunner runner;
    private final SimulationRegistry registry;
    /** How long every account borrowing an Xbox link waits after one of them was throttled or got a 503. */
    static final Duration BORROWERS_PAUSE = Duration.ofMinutes(15);
    Clock clock = Clock.systemUTC();
    /** Until when borrowers make no real call; null when they are not paused. */
    private volatile Instant borrowersPausedUntil;

    public SimulatedXboxGameGetter(@Qualifier("xboxGameGetter") ObjectProvider<XboxGameGetter> real,
                                   SimulatedCallRunner runner, SimulationRegistry registry) {
        super(null, null, null, null, Optional.empty(), null, Optional.empty(), null, null, null, null);
        this.real = real;
        this.runner = runner;
        this.registry = registry;
    }

    @Override
    public String name() {
        return "Xbox";
    }

    @Override
    public Optional<DetectedGame> getCurrentGame(UserAccount user) {
        return PresenceDetection.detect(runner, registry, SimulatedCalls.XBOX_PRESENCE, GetterConfig.Provider.XBOX,
                GameBinding.SourceType.XBOX, user, () -> realCall(user));
    }

    /**
     * The real getter's answer. Accounts borrowing an Xbox link all read the same real account, which is also the
     * member's own in production: once Xbox throttles one of them (or answers 503), they all pause for
     * {@link #BORROWERS_PAUSE}, so the comparison never gets the member limited.
     */
    private Optional<DetectedGame> realCall(UserAccount user) {
        boolean borrows = user.getId() != null && registry.borrowedXbox(user.getId()).isPresent();
        if (!borrows) {
            return real().getCurrentGame(user);
        }
        if (borrowersPaused()) {
            sample(user, null, "unavailable");
            throw DetectionTimeoutException.unavailable(name(), null);
        }
        try {
            Optional<DetectedGame> game = real().getCurrentGame(user);
            sample(user, game.orElse(null), null);
            return game;
        } catch (DetectionTimeoutException e) {
            // Only an unreachable Xbox pauses: a title it could not name says nothing about its limits
            if (e.unreachable()) {
                borrowersPausedUntil = clock.instant().plus(BORROWERS_PAUSE);
            }
            sample(user, null, e.unreachable() ? "unavailable" : "unidentified");
            throw e;
        }
    }

    /** Records the cycle of a borrowing account for the comparison; {@code source} null takes the one heard. */
    private void sample(UserAccount user, DetectedGame game, String source) {
        XboxComparisonSamples recorder = samples;
        if (recorder == null) {
            return;
        }
        String heard = recorder.takeSource(user.getId());
        XboxRealtimePresence presence = realtime == null ? null : realtime.getIfAvailable();
        String variant = presence == null ? "control" : presence.variantFor(user.getId()).key();
        recorder.record(new XboxComparisonSamples.Sample(clock.instant(), user.getId(), variant,
            game == null ? null : game.getSourceId(), game == null ? null : game.getSourceName(),
            source == null ? heard : source));
    }

    private volatile XboxComparisonSamples samples;
    private volatile ObjectProvider<XboxRealtimePresence> realtime;

    /** Where borrowing accounts' cycles are sampled, and whose variant they are in. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setComparison(XboxComparisonSamples samples, ObjectProvider<XboxRealtimePresence> realtime) {
        this.samples = samples;
        this.realtime = realtime;
    }

    /** Whether accounts borrowing an Xbox link are paused after a throttled call. */
    public boolean borrowersPaused() {
        Instant until = borrowersPausedUntil;
        return until != null && clock.instant().isBefore(until);
    }

    private XboxGameGetter real() {
        XboxGameGetter getter = real.getIfAvailable();
        if (getter == null) {
            throw new IllegalStateException("The real Xbox getter is not available");
        }
        return getter;
    }
}
