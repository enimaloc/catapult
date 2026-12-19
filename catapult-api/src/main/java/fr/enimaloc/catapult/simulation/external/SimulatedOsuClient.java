package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.service.enrichment.osu.OsuClient;
import fr.enimaloc.catapult.service.enrichment.osu.OsuData;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * osu! in the mock profile: any refresh token is renewed, every token reads the osu! account {@link #USER_ID}
 * ({@code Simulated}, osu!standard by default, ranked), whose latest pass is an S on a simulated map. The osu! source
 * still needs an application set in the admin Keys tab (any well-formed values).
 * Its osu!standard pp and ranks then improve with a simulated play every 10 minutes (see
 * {@link SimulatedMatches}), every third one failed; the plays come first in the recent scores.
 */
@Primary
@Component
@ConditionalOnBooleanProperty(name = "catapult.simulation.enabled")
public class SimulatedOsuClient implements OsuClient {

    public static final long USER_ID = 4_242_424L;
    private static final Instant WHEN = Instant.parse("2026-11-20T18:00:00Z");


    private final SimulatedMatches matches;

    @Autowired
    public SimulatedOsuClient() {
        this(Clock.systemUTC());
    }

    SimulatedOsuClient(Clock clock) {
        this.matches = new SimulatedMatches(clock);
    }
    @Override
    public OsuData.TokenGrant refresh(String refreshToken) {
        return new OsuData.TokenGrant("simulated-access", Instant.now().plus(Duration.ofHours(24)),
                "simulated-refresh");
    }

    @Override
    public OsuData.Me me(String accessToken) {
        int played = matches.played();
        OsuData.Statistics standard = new OsuData.Statistics(4_321.5 + played * 6.5, 12_345 - played * 35,
                678 - played * 2, 98.76, 23_456L + played, 1_234_567L, 101,
                42.0, 1_234, 9_876_543_210L, true);
        OsuData.Statistics taiko = new OsuData.Statistics(150.0, null, null, 91.2, 120L, 3_600L, 20, 10.0, 300,
                1_000_000L, false);
        return new OsuData.Me(USER_ID, "Simulated", "osu", "FR", standard,
                Map.of("osu", standard, "taiko", taiko));
    }

    @Override
    public List<OsuData.Score> recentScores(long osuUserId, String ruleset, int limit, String accessToken) {
        return plays(ruleset).stream().filter(OsuData.Score::passed).limit(Math.max(0, limit)).toList();
    }

    @Override
    public List<OsuData.Score> recentPlays(long osuUserId, String ruleset, int limit, String accessToken) {
        return plays(ruleset).stream().limit(Math.max(0, limit)).toList();
    }

    /** Every play, newest first: the simulated ones (a stable id each), then the two before the server started. */
    private List<OsuData.Score> plays(String ruleset) {
        List<OsuData.Score> plays = new ArrayList<>();
        for (int n = matches.played(); n >= 1; n--) {
            OsuData.Beatmap map = new OsuData.Beatmap(2_000L + n % 3, "Simulated Song " + (n % 3 + 1),
                    "Simulated Artist", "Extra", 6.1, "https://osu.ppy.sh/b/" + (2_000L + n % 3));
            plays.add(matches.lostMatch(n)
                    ? new OsuData.Score(10_000L + n, ruleset, "F", null, 88.4, 312, List.of(), false,
                            matches.endOf(n), map)
                    : new OsuData.Score(10_000L + n, ruleset, "S", 300.0 + n, 98.2, 1_024, List.of("HD"), true,
                            matches.endOf(n), map));
        }
        plays.add(new OsuData.Score(9_001L, ruleset, "S", 256.4, 97.5, 812, List.of("HD"), true, WHEN,
                new OsuData.Beatmap(1_001L, "Simulated Song", "Simulated Artist", "Insane", 5.42,
                        "https://osu.ppy.sh/b/1001")));
        plays.add(new OsuData.Score(9_000L, ruleset, "A", 180.0, 93.1, 640, List.of(), true, WHEN.minusSeconds(240),
                new OsuData.Beatmap(1_000L, "Another Song", "Simulated Artist", "Hard", 4.1,
                        "https://osu.ppy.sh/b/1000")));
        return plays;
    }
}
