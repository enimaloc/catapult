package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.service.enrichment.riot.RiotClient;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.Champion;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.Champions;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LeagueEntry;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LiveGame;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LolMatch;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LolSummoner;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.RiotAccountRef;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.TftMatch;
import fr.enimaloc.catapult.service.enrichment.riot.RiotNotFoundException;
import fr.enimaloc.catapult.service.enrichment.riot.RiotPlatform;
import fr.enimaloc.catapult.service.enrichment.riot.RiotPlatform.Cluster;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Riot in the mock profile: every Riot ID exists (its PUUID is derived from it) except a game name {@code ghost},
 * which Riot does not know; each summoner is level 312, Gold II in solo queue, playing Aatrox now, and Platinum IV in
 * Teamfight Tactics. Data Dragon answers patch 16.23.1 with three champions.
 * Its solo queue and Teamfight Tactics ranks then move with a simulated match every 10 minutes (see
 * {@link SimulatedMatches}), which the match routes list ({@code SIML_<n>} in solo queue, {@code SIMT_<n>} in ranked
 * Teamfight Tactics): won or lost as the ranks moved, a top 4 for a won Teamfight Tactics match.
 */
@Primary
@Component
@ConditionalOnBooleanProperty(name = "catapult.simulation.enabled")
public class SimulatedRiotClient implements RiotClient {

    static final String VERSION = "16.23.1";


    private static final String LOL_PREFIX = "SIML_";
    private static final String TFT_PREFIX = "SIMT_";
    private static final List<String> CHAMPIONS = List.of("Aatrox", "Ahri", "MonkeyKing");
    /** A simulated match lasts 9 minutes, ending on its 10-minute mark. */
    private static final int DURATION_SECONDS = 540;

    private final SimulatedMatches matches;

    @Autowired
    public SimulatedRiotClient() {
        this(Clock.systemUTC());
    }

    SimulatedRiotClient(Clock clock) {
        this.matches = new SimulatedMatches(clock);
    }
    @Override
    public RiotAccountRef accountByRiotId(Cluster cluster, String gameName, String tagLine) {
        if (gameName.toLowerCase(Locale.ROOT).equals("ghost")) {
            throw new RiotNotFoundException("simulated: no such Riot ID");
        }
        return new RiotAccountRef("sim-" + gameName.toLowerCase(Locale.ROOT) + "-" + tagLine.toLowerCase(Locale.ROOT),
                gameName, tagLine, "simulated");
    }

    @Override
    public LolSummoner lolSummoner(RiotPlatform platform, String puuid, String keyId) {
        return new LolSummoner(312, 6);
    }

    @Override
    public List<LeagueEntry> lolLeague(RiotPlatform platform, String puuid, String keyId) {
        return List.of(ranked("RANKED_SOLO_5x5", "GOLD", "II", 57, 61, 54, 22, 18),
                new LeagueEntry("RANKED_FLEX_SR", "SILVER", "I", 12, 10, 9));
    }

    @Override
    public Optional<LiveGame> lolActiveGame(RiotPlatform platform, String puuid, String keyId) {
        return Optional.of(new LiveGame("CLASSIC", "MATCHED", 420, 266,
                Instant.parse("2026-11-23T18:00:00Z"), 754L));
    }

    @Override
    public List<LeagueEntry> lolLeagueNow(RiotPlatform platform, String puuid, String keyId) {
        return lolLeague(platform, puuid, keyId);
    }

    @Override
    public List<LeagueEntry> tftLeagueNow(RiotPlatform platform, String puuid, String keyId) {
        return tftLeague(platform, puuid, keyId);
    }

    @Override
    public List<LeagueEntry> tftLeague(RiotPlatform platform, String puuid, String keyId) {
        return List.of(ranked("RANKED_TFT", "PLATINUM", "IV", 3, 22, 71, 30, 25));
    }

    private static final List<String> TIERS = List.of("IRON", "BRONZE", "SILVER", "GOLD", "PLATINUM", "EMERALD",
            "DIAMOND");
    private static final List<String> DIVISIONS = List.of("IV", "III", "II", "I");

    /**
     * A ranked entry after the simulated matches: {@code gain} LP a win, {@code loss} a defeat, crossing divisions
     * and tiers every 100 LP, between Iron IV 0 LP and Diamond I 99 LP.
     */
    private LeagueEntry ranked(String queue, String tier, String division, int lp, int wins, int losses, int gain,
                               int loss) {
        int start = TIERS.indexOf(tier) * 400 + DIVISIONS.indexOf(division) * 100 + lp;
        int ladder = Math.max(0, Math.min(TIERS.size() * 400 - 1, matches.rating(start, gain, loss)));
        return new LeagueEntry(queue, TIERS.get(ladder / 400), DIVISIONS.get(ladder % 400 / 100), ladder % 100,
                wins + matches.won(), losses + matches.lost());
    }

    @Override
    public List<String> lolMatchIds(Cluster cluster, String puuid, int count, String keyId) {
        return ids(LOL_PREFIX, count);
    }

    @Override
    public Optional<LolMatch> lolMatch(Cluster cluster, String matchId, String puuid, String keyId) {
        return number(LOL_PREFIX, matchId).map(n -> {
            boolean won = !matches.lostMatch(n);
            Instant end = matches.endOf(n);
            return new LolMatch(matchId, 420, end.minusSeconds(DURATION_SECONDS), end, DURATION_SECONDS,
                    CHAMPIONS.get(n % CHAMPIONS.size()), won ? 8 : 2, won ? 2 : 7, won ? 11 : 3,
                    won ? 202 : 150, won);
        });
    }

    @Override
    public List<String> tftMatchIds(Cluster cluster, String puuid, int count, String keyId) {
        return ids(TFT_PREFIX, count);
    }

    @Override
    public Optional<TftMatch> tftMatch(Cluster cluster, String matchId, String puuid, String keyId) {
        return number(TFT_PREFIX, matchId).map(n -> new TftMatch(matchId, 1100,
                matches.endOf(n).minusSeconds(DURATION_SECONDS), DURATION_SECONDS,
                matches.lostMatch(n) ? 5 + n % 4 : 1 + n % 4));
    }

    /** The ids of the latest {@code count} matches played, most recent first. */
    private List<String> ids(String prefix, int count) {
        List<String> ids = new ArrayList<>();
        for (int n = matches.played(); n >= 1 && ids.size() < count; n--) {
            ids.add(prefix + n);
        }
        return ids;
    }

    /** The number of a match played so far, from its id. */
    private Optional<Integer> number(String prefix, String matchId) {
        if (matchId == null || !matchId.startsWith(prefix)) {
            return Optional.empty();
        }
        try {
            int n = Integer.parseInt(matchId.substring(prefix.length()));
            return n >= 1 && n <= matches.played() ? Optional.of(n) : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    @Override
    public String latestVersion() {
        return VERSION;
    }

    @Override
    public Champions champions(String version, String locale) {
        return new Champions(version, Map.of("266", new Champion("Aatrox", "Aatrox"),
                "103", new Champion("Ahri", "Ahri"), "62", new Champion("MonkeyKing", "Wukong")));
    }
}
