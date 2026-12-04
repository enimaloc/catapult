package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.service.enrichment.rastats.RaAchievement;
import fr.enimaloc.catapult.service.enrichment.rastats.RaCredentials;
import fr.enimaloc.catapult.service.enrichment.rastats.RaGameProgress;
import fr.enimaloc.catapult.service.enrichment.rastats.RaKeyRejectedException;
import fr.enimaloc.catapult.service.enrichment.rastats.RaRecentGame;
import fr.enimaloc.catapult.service.enrichment.rastats.RaUser;
import fr.enimaloc.catapult.service.enrichment.rastats.RetroAchievementsClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * RetroAchievements in the mock profile: the user {@code simulated} played "Super Mario World" two minutes ago
 * (10 of 40 achievements, 8 of them in hardcore). The key {@code valid} is accepted, any other is rejected. The game
 * is still being played: from the start, one more achievement (10 points, in hardcore) every 2 minutes, until all 40.
 */
@Primary
@Component
@ConditionalOnBooleanProperty(name = "catapult.simulation.enabled")
public class SimulatedRetroAchievementsClient implements RetroAchievementsClient {

    static final String USER = "simulated";
    static final String ULID = "01J00000000000000000000SIM";
    static final int GAME_ID = 228;
    private static final String TITLE = "Super Mario World";
    private static final String CONSOLE = "SNES/Super Famicom";
    private static final int TOTAL = 40;
    private static final int EARNED = 10;
    private static final int HARDCORE = 8;
    private static final int POINTS = 10;
    private static final Duration UNLOCK_EVERY = Duration.ofMinutes(2);

    private final Clock clock;
    private final Instant start;

    @Autowired
    public SimulatedRetroAchievementsClient() {
        this(Clock.systemUTC());
    }

    SimulatedRetroAchievementsClient(Clock clock) {
        this.clock = clock;
        this.start = clock.instant();
    }

    @Override
    public Optional<RaUser> profile(String userOrUlid, RaCredentials credentials) {
        check(credentials);
        if (!USER.equals(userOrUlid) && !ULID.equals(userOrUlid)) {
            return Optional.empty();
        }
        int more = more();
        return Optional.of(new RaUser(USER, ULID, "https://example.invalid/ra/simulated.png", 1200 + POINTS * more,
                300, 2400 + 2 * POINTS * more,
                "Playing " + TITLE, GAME_ID, false));
    }

    @Override
    public List<RaRecentGame> recentlyPlayed(String ulid, int count, RaCredentials credentials) {
        check(credentials);
        if (!ULID.equals(ulid) || count < 1) {
            return List.of();
        }
        return List.of(new RaRecentGame(GAME_ID, CONSOLE, TITLE, "https://example.invalid/ra/smw.png",
                clock.instant().minus(Duration.ofMinutes(2)), TOTAL, earned(), hardcore(), POINTS * earned(),
                POINTS * hardcore(), POINTS * TOTAL));
    }

    @Override
    public Optional<RaGameProgress> progress(int gameId, String ulid, RaCredentials credentials) {
        check(credentials);
        if (gameId != GAME_ID) {
            return Optional.empty();
        }
        List<RaAchievement> all = achievements();
        return Optional.of(new RaGameProgress(GAME_ID, TITLE, CONSOLE, "https://example.invalid/ra/smw.png", TOTAL,
                6000, 2500, earned(), hardcore(), percent(earned()), percent(hardcore()), 120, null, null, all));
    }

    @Override
    public List<RaAchievement> recentAchievements(String ulid, int minutes, RaCredentials credentials) {
        check(credentials);
        if (!ULID.equals(ulid)) {
            return List.of();
        }
        Instant since = clock.instant().minus(Duration.ofMinutes(minutes));
        return achievements().stream()
                .filter(a -> a.dateEarned() != null && a.dateEarned().isAfter(since))
                .map(a -> new RaAchievement(a.id(), a.title(), a.description(), a.points(), a.trueRatio(),
                        a.badgeUrl(), a.displayOrder(), a.type(), a.numAwarded(), a.numAwardedHardcore(),
                        a.dateEarned(), a.dateEarnedHardcore(), GAME_ID, TITLE))
                .toList();
    }

    /** Every achievement in display order: the first ones two days ago, the next ones while the game is played. */
    private List<RaAchievement> achievements() {
        Instant base = start.minus(Duration.ofDays(2));
        int earned = earned();
        return IntStream.rangeClosed(1, TOTAL)
                .mapToObj(i -> {
                    Instant at = i <= EARNED ? base.plusSeconds(600L * i)
                            : i <= earned ? start.plus(UNLOCK_EVERY.multipliedBy(i - EARNED)) : null;
                    Instant hardcoreAt = i <= HARDCORE || i > EARNED ? at : null;
                    return new RaAchievement(1000 + i, "Achievement " + i, "Do the thing " + i + ".", POINTS, 20,
                            "https://example.invalid/ra/badge" + i + ".png", i, null, 5000 - i * 10, 2000 - i * 5,
                            at, hardcoreAt, null, null);
                })
                .toList();
    }

    /** The achievements unlocked since the start, each one in hardcore too. */
    private int more() {
        long more = Duration.between(start, clock.instant()).toSeconds() / UNLOCK_EVERY.toSeconds();
        return (int) Math.min(TOTAL - EARNED, Math.max(0, more));
    }

    private int earned() {
        return EARNED + more();
    }

    private int hardcore() {
        return HARDCORE + more();
    }

    private static String percent(int unlocked) {
        return String.format(Locale.ROOT, "%.2f%%", 100.0 * unlocked / TOTAL);
    }

    private static void check(RaCredentials credentials) {
        if (credentials == null || !"valid".equals(credentials.key())) {
            throw new RaKeyRejectedException();
        }
    }
}
