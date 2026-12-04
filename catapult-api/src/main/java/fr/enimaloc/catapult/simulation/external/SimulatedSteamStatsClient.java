package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Status;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamAchievementSchema;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamAchievementSchema.Definition;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamLibrary;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamPlayerAchievements;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamStatsClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

/**
 * Steam's personal stats in the mock profile: app 440 is owned (7 320 minutes) with 12 of 50 achievements
 * unlocked, the first one held by 0.4 % of the players; the Steam id {@code private} has no visible library.
 * Any other app has 20 achievements and 4 stats that progress while the server runs, so that the game events of a
 * simulated game follow them: 3 achievements unlocked at start then one more every 2 minutes, kills +1 every 20 s,
 * deaths +1 every 90 s, distance +3 m a second and one level every 5 minutes.
 */
@Primary
@Component
@ConditionalOnBooleanProperty(name = "catapult.simulation.enabled")
public class SimulatedSteamStatsClient implements SteamStatsClient {

    static final String APP_ID = "440";
    private static final int TOTAL = 50;
    private static final int UNLOCKED = 12;
    private static final Instant FIRST_UNLOCK = Instant.parse("2026-01-01T12:00:00Z");
    private static final int OTHER_TOTAL = 20;
    private static final int OTHER_UNLOCKED_AT_START = 3;
    private static final Duration OTHER_UNLOCK_EVERY = Duration.ofMinutes(2);
    private static final List<SteamAchievementSchema.StatDefinition> OTHER_STATS = List.of(
            new SteamAchievementSchema.StatDefinition("kills", "Enemies defeated"),
            new SteamAchievementSchema.StatDefinition("deaths", "Deaths"),
            new SteamAchievementSchema.StatDefinition("distance", "Distance travelled (m)"),
            new SteamAchievementSchema.StatDefinition("level", "Level"));

    private final Clock clock;
    private final Instant start;

    @Autowired
    public SimulatedSteamStatsClient() {
        this(Clock.systemUTC());
    }

    SimulatedSteamStatsClient(Clock clock) {
        this.clock = clock;
        this.start = clock.instant();
    }

    @Override
    public Optional<SteamLibrary> library(String steamId, String personalKeyOrNull) {
        if ("private".equals(steamId)) {
            return Optional.empty();
        }
        return Optional.of(new SteamLibrary(Map.of(APP_ID,
                new SteamLibrary.Entry(7_320, 120, Instant.parse("2026-11-20T20:00:00Z")))));
    }

    @Override
    public SteamPlayerAchievements playerAchievements(String steamId, String appId, String lang,
                                                      String personalKeyOrNull) {
        if ("private".equals(steamId)) {
            return SteamPlayerAchievements.of(Status.PRIVATE);
        }
        if (!APP_ID.equals(appId)) {
            Map<String, Instant> unlocked = new LinkedHashMap<>();
            for (int i = 1; i <= otherUnlocked(); i++) {
                unlocked.put(apiName(i), start.plus(OTHER_UNLOCK_EVERY.multipliedBy(i - OTHER_UNLOCKED_AT_START)));
            }
            return new SteamPlayerAchievements(Status.OK, unlocked);
        }
        Map<String, Instant> unlocked = new LinkedHashMap<>();
        for (int i = 1; i <= UNLOCKED; i++) {
            unlocked.put(apiName(i), FIRST_UNLOCK.plusSeconds(86_400L * i));
        }
        return new SteamPlayerAchievements(Status.OK, unlocked);
    }

    @Override
    public Optional<SteamAchievementSchema> schema(String appId, String lang) {
        if (!APP_ID.equals(appId)) {
            List<Definition> all = IntStream.rangeClosed(1, OTHER_TOTAL)
                    .mapToObj(i -> new Definition(apiName(i), "Simulated achievement " + i, "Do the thing " + i + ".",
                            "https://example.invalid/steam/" + i + ".jpg",
                            "https://example.invalid/steam/" + i + "_gray.jpg", false))
                    .toList();
            return Optional.of(new SteamAchievementSchema(all, OTHER_STATS));
        }
        List<Definition> all = IntStream.rangeClosed(1, TOTAL)
                .mapToObj(i -> new Definition(apiName(i), "Achievement " + i, "Do the thing " + i + ".",
                        "https://example.invalid/steam/" + i + ".jpg",
                        "https://example.invalid/steam/" + i + "_gray.jpg", i == TOTAL))
                .toList();
        return Optional.of(new SteamAchievementSchema(all,
                List.of(new SteamAchievementSchema.StatDefinition("total_kills", "Kills"))));
    }

    @Override
    public Optional<Map<String, BigDecimal>> userStats(String steamId, String appId, String personalKeyOrNull) {
        if (APP_ID.equals(appId)) {
            return Optional.of(Map.of("total_kills", BigDecimal.valueOf(42)));
        }
        long seconds = elapsed().toSeconds();
        Map<String, BigDecimal> stats = new LinkedHashMap<>();
        stats.put("kills", BigDecimal.valueOf(100 + seconds / 20));
        stats.put("deaths", BigDecimal.valueOf(10 + seconds / 90));
        stats.put("distance", BigDecimal.valueOf(5_000 + seconds * 3));
        stats.put("level", BigDecimal.valueOf(1 + seconds / 300));
        return Optional.of(stats);
    }

    @Override
    public Map<String, BigDecimal> globalPercentages(String appId) {
        if (!APP_ID.equals(appId)) {
            Map<String, BigDecimal> out = new LinkedHashMap<>();
            for (int i = 1; i <= OTHER_TOTAL; i++) {
                out.put(apiName(i), BigDecimal.valueOf(95 - i * 4L));
            }
            return out;
        }
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (int i = 1; i <= TOTAL; i++) {
            out.put(apiName(i), i == 1 ? new BigDecimal("0.4") : BigDecimal.valueOf(10 + i));
        }
        return out;
    }

    private int otherUnlocked() {
        long more = elapsed().toSeconds() / OTHER_UNLOCK_EVERY.toSeconds();
        return (int) Math.min(OTHER_TOTAL, OTHER_UNLOCKED_AT_START + more);
    }

    private Duration elapsed() {
        return Duration.between(start, clock.instant());
    }

    private static String apiName(int i) {
        return "ACH_" + i;
    }
}
