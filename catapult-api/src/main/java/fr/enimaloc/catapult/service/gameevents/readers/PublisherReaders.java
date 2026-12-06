package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.enrichment.FetchBudget;
import fr.enimaloc.catapult.service.enrichment.RefusedAfterSending;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStats;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStatsService;
import fr.enimaloc.catapult.service.enrichment.bungie.BungieStats;
import fr.enimaloc.catapult.service.enrichment.bungie.BungieStatsService;
import fr.enimaloc.catapult.service.enrichment.chess.ChessRating;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStats;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStatsService;
import fr.enimaloc.catapult.service.enrichment.chess.ChesscomFinishedGame;
import fr.enimaloc.catapult.service.enrichment.chess.LichessGame;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitModels.LastMatch;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStats;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStatsService;
import fr.enimaloc.catapult.service.enrichment.hypixel.HypixelStats;
import fr.enimaloc.catapult.service.enrichment.hypixel.HypixelStatsService;
import fr.enimaloc.catapult.service.enrichment.osu.OsuData;
import fr.enimaloc.catapult.service.enrichment.osu.OsuStats;
import fr.enimaloc.catapult.service.enrichment.osu.OsuStatsService;
import fr.enimaloc.catapult.service.enrichment.publisher.PublisherGames;
import fr.enimaloc.catapult.service.enrichment.publisher.PublisherGames.RiotGame;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LolMatch;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.RiotMatch;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.TftMatch;
import fr.enimaloc.catapult.service.enrichment.riot.RiotStats;
import fr.enimaloc.catapult.service.enrichment.riot.RiotStatsService;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Status;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellStats;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellStatsService;
import fr.enimaloc.catapult.service.gameevents.Match;
import fr.enimaloc.catapult.service.gameevents.MatchSummaries;
import fr.enimaloc.catapult.service.gameevents.NotableStats;
import fr.enimaloc.catapult.service.gameevents.PollerShare;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.Snapshot;
import fr.enimaloc.catapult.service.gameevents.StatValue;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * The publishers' readers (Blizzard, Bungie, Riot, FACEIT, chess, osu!, Hypixel, Supercell): their stats only
 * move at the end of a match, so they are read through their services and caches (2 to 10 minutes). The finished
 * matches (Riot, FACEIT, osu!, chess) are read straight from the publisher, within the poller's share of its quota
 * (chess has none: its sites only ask for one request at a time, which the poller never waits for).
 */
@Component
public class PublisherReaders {

    private final Map<ProviderKey, StatsReader> readers = new LinkedHashMap<>();

    @Autowired
    public PublisherReaders(BlizzardStatsService blizzard, BungieStatsService bungie, RiotStatsService riot,
                            FaceitStatsService faceit, ChessStatsService chess, OsuStatsService osu,
                            HypixelStatsService hypixel, SupercellStatsService supercell, PollerShare share) {
        this(blizzard, bungie, riot, faceit, chess, osu, hypixel, supercell, share, Clock.systemUTC());
    }

    PublisherReaders(BlizzardStatsService blizzard, BungieStatsService bungie, RiotStatsService riot,
                     FaceitStatsService faceit, ChessStatsService chess, OsuStatsService osu,
                     HypixelStatsService hypixel, SupercellStatsService supercell, PollerShare share, Clock clock) {
        add(new Reader<BlizzardStats>(ProviderKey.BLIZZARD, BlizzardStats::status,
                (game, igdbId) -> PublisherGames.blizzard(game, igdbId).isPresent()
                        || PublisherGames.isBlizzardVariant(game),
                (target, user) -> blizzard.forDetected(user, target.game(), target.igdbId(), Locale.FRANCE,
                        FetchBudget.UNLIMITED), PublisherReaders::blizzard));
        add(new Reader<BungieStats>(ProviderKey.BUNGIE, BungieStats::status,
                (game, igdbId) -> PublisherGames.bungie(igdbId).isPresent(),
                (target, user) -> bungie.forDetected(user, target.igdbId(), Locale.FRANCE, FetchBudget.UNLIMITED),
                PublisherReaders::bungie));
        add(new RiotReader(riot, share, clock));
        add(new FaceitReader(faceit, share, clock));
        add(new ChessReader(chess, clock));
        add(new OsuReader(osu, share));
        add(new Reader<HypixelStats>(ProviderKey.HYPIXEL, HypixelStats::status,
                (game, igdbId) -> hypixel.gameOf(game, igdbId).isPresent(),
                (target, user) -> hypixel.forDetected(user, target.game(), target.igdbId(), FetchBudget.UNLIMITED),
                PublisherReaders::hypixel));
        add(new Reader<SupercellStats>(ProviderKey.SUPERCELL, SupercellStats::status,
                (game, igdbId) -> supercell.gameOf(igdbId, game.getSourceName()).isPresent(),
                (target, user) -> supercell.forDetected(user, target.igdbId(), target.game().getSourceName(),
                        FetchBudget.UNLIMITED), PublisherReaders::supercell));
    }

    private void add(StatsReader reader) {
        readers.put(reader.provider(), reader);
    }

    public List<StatsReader> all() {
        return List.copyOf(readers.values());
    }

    public StatsReader reader(ProviderKey provider) {
        return readers.get(provider);
    }

    /** What a publisher's stats show, put in a reading. */
    private interface Extract<T> {
        void into(T stats, Map<String, Achievement> unlocked, Map<String, StatValue> values);
    }

    private interface Fetch<T> {
        Optional<T> fetch(StatsReader.Resolved target, UserAccount user);
    }

    private static class Reader<T> implements StatsReader {
        private final ProviderKey provider;
        private final Function<T, Status> status;
        private final BiPredicate<DetectedGame, String> covers;
        private final Fetch<T> fetch;
        private final Extract<T> extract;

        Reader(ProviderKey provider, Function<T, Status> status, BiPredicate<DetectedGame, String> covers,
               Fetch<T> fetch, Extract<T> extract) {
            this.provider = provider;
            this.status = status;
            this.covers = covers;
            this.fetch = fetch;
            this.extract = extract;
        }

        @Override
        public ProviderKey provider() {
            return provider;
        }

        @Override
        public boolean producesAchievements() {
            // World of Warcraft's recent achievements; the other publishers have none
            return provider == ProviderKey.BLIZZARD;
        }

        @Override
        public boolean covers(DetectedGame game, String igdbId) {
            return covers.test(game, igdbId);
        }

        @Override
        public Optional<Resolved> resolve(UserAccount user, DetectedGame game, String igdbId) {
            Resolved target = new Resolved(provider, igdbId == null ? "" : igdbId, game, igdbId);
            try {
                return fetch.fetch(target, user).map(found -> target);
            } catch (RuntimeException e) {
                return Optional.empty();
            }
        }

        @Override
        public ReadResult read(UserAccount user, Resolved target, Set<String> ruleStats, boolean matches) {
            return ReaderSupport.guarded(provider, () -> {
                Optional<T> found = fetch.fetch(target, user);
                if (found.isEmpty() || status.apply(found.get()) != Status.OK) {
                    return new ReadResult.Skipped(found.isEmpty() ? "absent" : String.valueOf(status.apply(found.get())));
                }
                Map<String, Achievement> unlocked = new LinkedHashMap<>();
                Map<String, StatValue> values = new LinkedHashMap<>();
                extract.into(found.get(), unlocked, values);
                // Matches wanted but the poller's share spent, or the publisher failing: the whole reading is
                // skipped, so that the reference keeps the matches already seen and a new one comes next reading
                List<Match> played = matches && producesMatches() ? matches(user, target, found.get()) : List.of();
                return new ReadResult.Ok(new Snapshot(unlocked, values, played));
            });
        }

        @Override
        public ReadResult readMatches(UserAccount user, Resolved target) {
            if (!producesMatches()) {
                return new ReadResult.Skipped("no matches");
            }
            return ReaderSupport.guarded(provider, () -> {
                List<Match> played = matches(user, target, null);
                return played.isEmpty() ? new ReadResult.Skipped("no match read")
                        : new ReadResult.Ok(new Snapshot(Map.of(), Map.of(), played));
            });
        }

        /**
         * The finished matches, most recent first, for a reader that {@linkplain #producesMatches produces} some;
         * {@code stats} are the reading's, null when the matches are read alone.
         */
        List<Match> matches(UserAccount user, Resolved target, T stats) {
            return List.of();
        }
    }

    /**
     * The last rating read again by key (a member and a queue), trusted over the cached one for
     * {@link #LAST_READ_VALID}: the rank caches' lifetime, after which the cached rating is at least as recent (and saw
     * the games played meanwhile, off stream too).
     */
    static final class FreshRatings {

        static final Duration LAST_READ_VALID = Duration.ofMinutes(10);

        /** A rating read again, and when. */
        private record Read(int value, Instant at) {
        }

        private final Map<String, Read> lastRead = new ConcurrentHashMap<>();
        private final Clock clock;

        FreshRatings(Clock clock) {
            this.clock = clock;
        }

        /**
         * The rating before {@code after} (read again just now): the last one read again for {@code key} when still
         * valid, else {@code cached}; {@code after} is then the last one read. Null when none is known.
         */
        Integer before(String key, int after, Supplier<Integer> cached) {
            Instant now = clock.instant();
            Read last = lastRead.get(key);
            Integer before = last != null && now.isBefore(last.at().plus(LAST_READ_VALID)) ? last.value()
                    : cached.get();
            lastRead.put(key, new Read(after, now));
            return before;
        }

        /** Whether a change goes against the match's result (another match's, or a decay): not this one's. */
        static boolean againstResult(String result, int delta) {
            return "win".equals(result) ? delta < 0 : "loss".equals(result) && delta > 0;
        }
    }

    /**
     * Riot: the ranks through the stats service and its cache, the finished matches (League of Legends, Teamfight
     * Tactics) straight from Riot. A ranked match's LP change is the rank read again right now against the one seen
     * before (the last one read again for that queue, else the cached one).
     */
    private static final class RiotReader extends Reader<RiotStats> {

        /** The ranked queues by queue id, as the league routes name them. */
        private static final Map<Integer, String> RANKED = Map.of(420, "RANKED_SOLO_5x5", 440, "RANKED_FLEX_SR",
                1100, "RANKED_TFT", 1160, "RANKED_TFT_DOUBLE_UP");
        private static final Map<Integer, String> QUEUES = Map.ofEntries(Map.entry(420, "solo"),
                Map.entry(440, "flex"), Map.entry(400, "normal"), Map.entry(430, "normal"), Map.entry(490, "normal"),
                Map.entry(450, "aram"), Map.entry(1700, "arena"), Map.entry(1710, "arena"),
                Map.entry(1100, "tft-ranked"), Map.entry(1090, "tft-normal"), Map.entry(1130, "tft-hyper-roll"),
                Map.entry(1160, "tft-double-up"));
        private static final List<String> TIERS = List.of("IRON", "BRONZE", "SILVER", "GOLD", "PLATINUM", "EMERALD",
                "DIAMOND");
        private static final List<String> APEX = List.of("MASTER", "GRANDMASTER", "CHALLENGER");
        private static final List<String> DIVISIONS = List.of("IV", "III", "II", "I");

        private final RiotStatsService riot;
        private final PollerShare share;
        /** The last rank read again (on the {@link #ladder}), by member and queue. */
        private final FreshRatings ranks;

        RiotReader(RiotStatsService riot, PollerShare share, Clock clock) {
            super(ProviderKey.RIOT, RiotStats::status, (game, igdbId) -> riot.gameOf(igdbId).isPresent(),
                    (target, user) -> riot.forDetected(user, target.igdbId(), Locale.FRANCE, FetchBudget.UNLIMITED),
                    PublisherReaders::riot);
            this.riot = riot;
            this.share = share;
            this.ranks = new FreshRatings(clock);
        }

        @Override
        public boolean producesMatches() {
            return true;
        }

        @Override
        List<Match> matches(UserAccount user, Resolved target, RiotStats stats) {
            return riot.matches(user, target.igdbId(), ReaderSupport.share(share, PollerShare.Pool.RIOT))
                    .orElse(List.of()).stream().map(RiotReader::match).toList();
        }

        @Override
        public Optional<Map<String, Object>> ratingDelta(UserAccount user, Resolved target, Match match) {
            String queueType = match.detail().get("queueId") instanceof Integer queueId ? RANKED.get(queueId) : null;
            if (queueType == null) {
                return Optional.empty();
            }
            RiotGame game = queueType.startsWith("RANKED_TFT") ? RiotGame.TFT : RiotGame.LOL;
            Integer after = riot.freshLeague(user, game, ReaderSupport.share(share, PollerShare.Pool.RIOT))
                    .flatMap(entries -> entries.stream().filter(e -> queueType.equals(e.queueType())).findFirst())
                    .map(e -> ladder(e.tier(), e.rank(), e.leaguePoints())).orElse(null);
            if (after == null) {
                return Optional.empty();
            }
            Integer before = ranks.before(user.getId() + ":" + queueType, after,
                    () -> cached(user, target, queueType));
            if (before == null || before.equals(after)) {
                return Optional.empty();
            }
            int delta = after - before;
            // A League of Legends change against the result is another match's (or a decay): not this one's
            if (game == RiotGame.LOL && FreshRatings.againstResult(match.result(), delta)) {
                return Optional.empty();
            }
            return Optional.of(Map.of("lpDelta", delta));
        }

        /** The rank of {@code queueType} the cached stats show, on the ladder; null when they show none. */
        private Integer cached(UserAccount user, Resolved target, String queueType) {
            Optional<RiotStats> stats = riot.forDetected(user, target.igdbId(), Locale.FRANCE, FetchBudget.UNLIMITED);
            RiotStats.Rank rank = stats.map(s -> switch (queueType) {
                case "RANKED_SOLO_5x5" -> s.lol() == null || s.lol().ranked() == null ? null : s.lol().ranked().solo();
                case "RANKED_FLEX_SR" -> s.lol() == null || s.lol().ranked() == null ? null : s.lol().ranked().flex();
                case "RANKED_TFT" -> s.tft() == null ? null : s.tft().rank();
                default -> null;
            }).orElse(null);
            return rank == null ? null : ladder(rank.tier(), rank.division(), rank.leaguePoints());
        }

        /**
         * A rank as LP from Iron IV 0 LP: 100 LP a division, 400 a tier; Master and above share one LP count, from
         * the top of Diamond. Null for a rank that cannot be placed.
         */
        static Integer ladder(String tier, String division, int leaguePoints) {
            if (tier == null) {
                return null;
            }
            if (APEX.contains(tier)) {
                return TIERS.size() * 400 + leaguePoints;
            }
            int t = TIERS.indexOf(tier);
            int d = division == null ? -1 : DIVISIONS.indexOf(division);
            return t < 0 || d < 0 ? null : t * 400 + d * 100 + leaguePoints;
        }

        static Match match(RiotMatch riotMatch) {
            Map<String, Object> detail = new LinkedHashMap<>();
            Instant start;
            Instant end;
            Integer duration;
            String result;
            if (riotMatch instanceof LolMatch lol) {
                duration = lol.durationSeconds();
                end = lol.gameEnd() != null ? lol.gameEnd()
                        : lol.gameStart() != null && duration != null ? lol.gameStart().plusSeconds(duration) : null;
                start = lol.gameStart() != null ? lol.gameStart()
                        : end != null && duration != null ? end.minusSeconds(duration) : null;
                result = lol.win() ? "win" : "loss";
                queue(detail, lol.queueId());
                if (lol.champion() != null) {
                    detail.put("champion", lol.champion());
                }
                detail.put("kills", lol.kills());
                detail.put("deaths", lol.deaths());
                detail.put("assists", lol.assists());
                detail.put("kda", lol.kills() + "/" + lol.deaths() + "/" + lol.assists());
                detail.put("cs", lol.cs());
            } else {
                TftMatch tft = (TftMatch) riotMatch;
                duration = tft.durationSeconds();
                start = tft.gameStart();
                end = start != null && duration != null ? start.plusSeconds(duration) : null;
                // A top 4 is a win in Teamfight Tactics
                result = tft.placement() == null ? null : tft.placement() <= 4 ? "win" : "loss";
                queue(detail, tft.queueId());
                if (tft.placement() != null) {
                    detail.put("placement", tft.placement());
                }
            }
            return new Match(riotMatch.id(), start, end, result, duration,
                    MatchSummaries.summary(ProviderKey.RIOT, result, detail), detail);
        }

        private static void queue(Map<String, Object> detail, Integer queueId) {
            if (queueId != null) {
                detail.put("queue", QUEUES.getOrDefault(queueId, "other"));
                detail.put("queueId", queueId);
            }
        }
    }

    /**
     * FACEIT: the Counter-Strike 2 profile through the stats service and its cache, the last match straight from
     * FACEIT (one match a reading: FACEIT gives only the last one). A match's Elo change is the Elo read again right
     * now against the one seen before (the last one read again, else the cached one).
     */
    private static final class FaceitReader extends Reader<FaceitStats> {

        private final FaceitStatsService faceit;
        private final PollerShare share;
        /** The last Elo read again, by member. */
        private final FreshRatings elo;

        FaceitReader(FaceitStatsService faceit, PollerShare share, Clock clock) {
            super(ProviderKey.FACEIT, FaceitStats::status, (game, igdbId) -> faceit.gameOf(game, igdbId).isPresent(),
                    (target, user) -> faceit.forDetected(user, target.game(), target.igdbId(), FetchBudget.UNLIMITED),
                    PublisherReaders::faceit);
            this.faceit = faceit;
            this.share = share;
            this.elo = new FreshRatings(clock);
        }

        @Override
        public boolean producesMatches() {
            return true;
        }

        @Override
        List<Match> matches(UserAccount user, Resolved target, FaceitStats stats) {
            PublisherGames.FaceitGame game = stats != null ? stats.game()
                    : faceit.gameOf(target.game(), target.igdbId()).orElseThrow(() ->
                            new IllegalStateException("No FACEIT game for " + target.igdbId()));
            return faceit.lastMatch(user, game, ReaderSupport.share(share, PollerShare.Pool.FACEIT))
                    .flatMap(FaceitReader::match).stream().toList();
        }

        @Override
        public Optional<Map<String, Object>> ratingDelta(UserAccount user, Resolved target, Match match) {
            Integer after = faceit.freshElo(user, ReaderSupport.share(share, PollerShare.Pool.FACEIT)).orElse(null);
            if (after == null) {
                return Optional.empty();
            }
            Integer before = elo.before(user.getId().toString(), after, () -> cached(user, target));
            if (before == null || before.equals(after)) {
                return Optional.empty();
            }
            int delta = after - before;
            if (FreshRatings.againstResult(match.result(), delta)) {
                return Optional.empty();
            }
            return Optional.of(Map.of("eloDelta", delta));
        }

        /** The Elo the cached stats show; null when they show none. */
        private Integer cached(UserAccount user, Resolved target) {
            return faceit.forDetected(user, target.game(), target.igdbId(), FetchBudget.UNLIMITED)
                    .map(FaceitStats::cs2).map(FaceitStats.Cs2Stats::elo).orElse(null);
        }

        /** The match; none without an id or an end, which could not be told apart from the next one. */
        static Optional<Match> match(LastMatch last) {
            if (last.matchId() == null || last.finishedAt() == null) {
                return Optional.empty();
            }
            String result = last.won() == null ? null : last.won() ? "win" : "loss";
            Map<String, Object> detail = new LinkedHashMap<>();
            String map = mapName(last.map());
            if (map != null) {
                detail.put("map", map);
            }
            String score = score(last.score(), last.won());
            if (score != null) {
                detail.put("score", score);
            }
            if (last.kills() != null) {
                detail.put("kills", last.kills());
            }
            if (last.deaths() != null) {
                detail.put("deaths", last.deaths());
            }
            if (last.kills() != null && last.deaths() != null) {
                detail.put("kd", last.kills() + "/" + last.deaths());
            }
            if (last.kd() != null) {
                detail.put("kdRatio", last.kd());
            }
            return Optional.of(new Match(last.matchId(), null, last.finishedAt(), result, null,
                    MatchSummaries.summary(ProviderKey.FACEIT, result, detail), detail));
        }

        /** {@code de_mirage} as {@code Mirage}; the name as is when it has no prefix. */
        static String mapName(String map) {
            if (map == null || map.isBlank()) {
                return null;
            }
            String name = map.replaceFirst("^(de|cs|ar|gd)_", "").replace('_', ' ');
            return name.isEmpty() ? map : Character.toUpperCase(name.charAt(0)) + name.substring(1);
        }

        /**
         * FACEIT's score ({@code 13 / 11}, the teams in FACEIT's order) as the member's team first ({@code 11-13}
         * for a loss): the higher one is the winner's. As is when it is not two numbers or the result is unknown.
         */
        static String score(String score, Boolean won) {
            if (score == null || score.isBlank()) {
                return null;
            }
            String[] parts = score.split("/");
            if (won == null || parts.length != 2) {
                return score.trim();
            }
            try {
                int a = Integer.parseInt(parts[0].trim());
                int b = Integer.parseInt(parts[1].trim());
                int high = Math.max(a, b);
                int low = Math.min(a, b);
                return won ? high + "-" + low : low + "-" + high;
            } catch (NumberFormatException e) {
                return score.trim();
            }
        }
    }

    /**
     * osu!: the profile through the stats service and its cache, the latest plays (passed and failed) straight from
     * osu!, each one a "match": a passed play is a win, a failed one has no result.
     */
    private static final class OsuReader extends Reader<OsuStats> {

        private final OsuStatsService osu;
        private final PollerShare share;

        OsuReader(OsuStatsService osu, PollerShare share) {
            super(ProviderKey.OSU, OsuStats::status, (game, igdbId) -> PublisherGames.osu(igdbId).isPresent(),
                    (target, user) -> osu.forDetected(user, target.igdbId(), FetchBudget.UNLIMITED),
                    PublisherReaders::osu);
            this.osu = osu;
            this.share = share;
        }

        @Override
        public boolean producesMatches() {
            return true;
        }

        /**
         * The plays first: that read never waits for the osu! limiter, and the stats read after it may (a cache
         * miss sends two calls 1.2 s apart), which would leave no slot free now for the plays.
         */
        @Override
        public ReadResult read(UserAccount user, Resolved target, Set<String> ruleStats, boolean matches) {
            if (!matches) {
                return super.read(user, target, ruleStats, false);
            }
            return ReaderSupport.guarded(provider(), () -> {
                Optional<List<OsuData.Score>> asked = osu.recentPlays(user,
                        ReaderSupport.share(share, PollerShare.Pool.OSU));
                List<Match> plays = asked.orElse(List.of()).stream().map(OsuReader::match).toList();
                ReadResult stats = super.read(user, target, ruleStats, false);
                if (stats instanceof ReadResult.Skipped skipped && skipped.refusedLocally() && asked.isPresent()) {
                    // the plays were asked: trying again at once would ask them again
                    return new ReadResult.Skipped(skipped.reason(), false);
                }
                return stats instanceof ReadResult.Ok ok
                        ? new ReadResult.Ok(new Snapshot(ok.snapshot().unlocked(), ok.snapshot().stats(), plays))
                        : stats;
            });
        }

        @Override
        public ReadResult readMatches(UserAccount user, Resolved target) {
            return ReaderSupport.guarded(provider(), () -> {
                List<Match> plays = osu.recentPlays(user, ReaderSupport.share(share, PollerShare.Pool.OSU))
                        .orElse(List.of()).stream().map(OsuReader::match).toList();
                return plays.isEmpty() ? new ReadResult.Skipped("no match read")
                        : new ReadResult.Ok(new Snapshot(Map.of(), Map.of(), plays));
            });
        }

        static Match match(OsuData.Score score) {
            String result = score.passed() ? "win" : null;
            Map<String, Object> detail = new LinkedHashMap<>();
            OsuData.Beatmap map = score.beatmap();
            if (map != null) {
                putIfPresent(detail, "title", map.title());
                putIfPresent(detail, "artist", map.artist());
                putIfPresent(detail, "version", map.version());
                putIfPresent(detail, "stars", map.starRating());
            }
            putIfPresent(detail, "rank", grade(score.rank()));
            putIfPresent(detail, "pp", score.pp());
            putIfPresent(detail, "accuracy", score.accuracy() == null ? null
                    : Math.round(score.accuracy() * 100) / 100.0);
            putIfPresent(detail, "combo", score.maxCombo());
            if (score.mods() != null && !score.mods().isEmpty()) {
                detail.put("mods", String.join(",", score.mods()));
            }
            detail.put("passed", score.passed());
            if (map != null) {
                putIfPresent(detail, "url", map.url());
            }
            return new Match(String.valueOf(score.id()), null, score.endedAt(), result, null,
                    MatchSummaries.summary(ProviderKey.OSU, result, detail), detail);
        }

        /** osu!'s grade as players say it: SS for X, S for the silver S. */
        static String grade(String rank) {
            if (rank == null || rank.isBlank()) {
                return null;
            }
            return switch (rank) {
                case "X", "XH" -> "SS";
                case "SH" -> "S";
                default -> rank;
            };
        }
    }

    /**
     * Chess: the ratings through the stats service and its cache, the finished games straight from the sites (never
     * waiting for their slot): the Chess.com archive of the month, and of the previous one in the month's first
     * hours (a game finished just before midnight is there), and the last Lichess games. A Lichess game brings its
     * rating change; a Chess.com game's is its rating after the game against the one the previous reading showed.
     */
    private static final class ChessReader extends Reader<ChessStats> {

        /** How long into a month the previous month's archive is still read. */
        static final Duration PREVIOUS_MONTH_FOR = Duration.ofHours(6);
        static final int LICHESS_MAX = 5;
        /** The Chess.com games kept in a reading: the latest ones (a month can hold thousands). */
        static final int CHESSCOM_KEPT = 20;
        /** The members whose last readings are remembered: the ones read the longest ago are forgotten. */
        static final int MEMBERS_KEPT = 1000;

        /** The stats of a reading, and when it was made. */
        private record Reading(ChessStats stats, Instant at) {
        }

        /** The game before a Chess.com game in the same time class, in the archive read: its end, its rating. */
        private record Earlier(Instant end, Integer rating) {
        }

        /** A member's last two readings with their games, and the earlier game of each Chess.com game read. */
        private record Memory(Reading previous, Reading current, Map<String, Earlier> earlier) {
        }

        private final ChessStatsService chess;
        private final Clock clock;
        private final Map<UUID, Memory> memory = Collections.synchronizedMap(
                new LinkedHashMap<>(64, 0.75f, true) {
                    @Override
                    protected boolean removeEldestEntry(Map.Entry<UUID, Memory> eldest) {
                        return size() > MEMBERS_KEPT;
                    }
                });

        ChessReader(ChessStatsService chess, Clock clock) {
            super(ProviderKey.CHESS, ChessStats::status, PublisherGames::chess,
                    (target, user) -> chess.forDetected(user, target.game(), target.igdbId(), FetchBudget.UNLIMITED),
                    PublisherReaders::chess);
            this.chess = chess;
            this.clock = clock;
        }

        @Override
        public boolean producesMatches() {
            return true;
        }

        @Override
        List<Match> matches(UserAccount user, Resolved target, ChessStats stats) {
            Instant now = clock.instant();
            YearMonth month = YearMonth.from(now.atZone(ZoneOffset.UTC));
            List<ChesscomFinishedGame> archive = new ArrayList<>();
            List<LichessGame> lichess;
            boolean sent = false;
            try {
                if (now.isBefore(month.atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant()
                        .plus(PREVIOUS_MONTH_FOR))) {
                    Optional<List<ChesscomFinishedGame>> previous = chess.chesscomArchive(user, month.minusMonths(1));
                    sent = previous.isPresent();
                    previous.ifPresent(archive::addAll);
                }
                Optional<List<ChesscomFinishedGame>> current = chess.chesscomArchive(user, month);
                sent |= current.isPresent();
                current.ifPresent(archive::addAll);
                lichess = chess.lichessGames(user, LICHESS_MAX).orElse(List.of());
            } catch (RuntimeException e) {
                // a site refused after the other was asked: trying again at once would ask it again
                throw RefusedAfterSending.ifSent(sent, e);
            }
            archive.sort(Comparator.comparing(ChesscomFinishedGame::endTime));
            List<ChesscomFinishedGame> kept = archive.subList(Math.max(0, archive.size() - CHESSCOM_KEPT),
                    archive.size());
            Set<String> keptUrls = kept.stream().map(ChesscomFinishedGame::url).collect(Collectors.toSet());
            // the earlier game of each kept game only (a month can hold thousands), searched in the whole archive
            Map<String, Earlier> earlier = new HashMap<>();
            Map<String, ChesscomFinishedGame> lastOfClass = new HashMap<>();
            for (ChesscomFinishedGame game : archive) {
                if (!game.rated()) {
                    // an unrated game moves no rating: it is no one's earlier game
                    continue;
                }
                ChesscomFinishedGame last = lastOfClass.put(String.valueOf(game.timeClass()), game);
                if (last != null && keptUrls.contains(game.url())) {
                    earlier.put(game.url(), new Earlier(last.endTime(), last.ratingAfter()));
                }
            }
            List<Match> played = new ArrayList<>();
            kept.reversed().forEach(game -> played.add(match(game)));
            lichess.forEach(game -> played.add(match(game)));
            // only once every game was read: a skipped reading leaves the previous one as it was; the games read
            // alone (no stats) leave the last stats read as the rating before them
            memory.compute(user.getId(), (id, old) -> stats == null
                    ? new Memory(old == null ? null : old.current(), old == null ? null : old.current(),
                    Map.copyOf(earlier))
                    : new Memory(old == null ? null : old.current(), new Reading(stats, now), Map.copyOf(earlier)));
            return played;
        }

        /**
         * A Chess.com game's change: its rating after the game against the one before, which is the previous
         * reading's rating of that time class when it can be trusted (read within the last minutes, last played
         * before this game and not before the earlier game of the archive), else the rating the earlier game of the
         * archive left. Lichess games bring theirs; an unrated game has none.
         */
        @Override
        public Optional<Map<String, Object>> ratingDelta(UserAccount user, Resolved target, Match match) {
            Memory known = memory.get(user.getId());
            if (!"chesscom".equals(match.detail().get("site")) || known == null
                    || Boolean.FALSE.equals(match.detail().get("rated"))
                    || !(match.detail().get("rating") instanceof Integer after)) {
                return Optional.empty();
            }
            Earlier earlier = known.earlier().get(match.id());
            Integer before = previousRating(known.previous(), String.valueOf(match.detail().get("cadence")),
                    match.endedAt(), earlier);
            if (before == null && earlier != null) {
                before = earlier.rating();
            }
            if (before == null || before.equals(after)) {
                return Optional.empty();
            }
            int delta = after - before;
            if (FreshRatings.againstResult(match.result(), delta)) {
                return Optional.empty();
            }
            return Optional.of(Map.of("ratingDelta", delta));
        }

        /** The previous reading's rating of {@code cadence} when it is the one just before the game; else null. */
        private Integer previousRating(Reading previous, String cadence, Instant end, Earlier earlier) {
            if (previous == null || end == null
                    || !clock.instant().isBefore(previous.at().plus(FreshRatings.LAST_READ_VALID))
                    || previous.stats().chesscom() == null || previous.stats().chesscom().ratings() == null) {
                return null;
            }
            ChessRating rating = previous.stats().chesscom().ratings().get(cadence);
            if (rating == null || rating.rating() == null || rating.lastPlayed() == null) {
                return null;
            }
            // last played at or after this game: it already counts it; before the earlier game: it misses that one
            if (!rating.lastPlayed().isBefore(end)
                    || earlier != null && rating.lastPlayed().isBefore(earlier.end())) {
                return null;
            }
            return rating.rating();
        }

        static Match match(ChesscomFinishedGame game) {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("site", "chesscom");
            putIfPresent(detail, "cadence", game.timeClass());
            putIfPresent(detail, "color", game.color());
            putIfPresent(detail, "opponent", game.opponent());
            putIfPresent(detail, "opponentRating", game.opponentRating());
            putIfPresent(detail, "rating", game.ratingAfter());
            detail.put("rated", game.rated());
            detail.put("url", game.url());
            return new Match(game.url(), null, game.endTime(), game.result(), null,
                    MatchSummaries.summary(ProviderKey.CHESS, game.result(), detail), detail);
        }

        static Match match(LichessGame game) {
            String result = game.winner() == null ? "draw" : game.winner().equals(game.color()) ? "win" : "loss";
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("site", "lichess");
            putIfPresent(detail, "cadence", game.speed());
            putIfPresent(detail, "color", game.color());
            putIfPresent(detail, "opponent", game.opponent());
            putIfPresent(detail, "opponentRating", game.opponentRating());
            putIfPresent(detail, "ratingDelta", game.ratingDiff());
            detail.put("url", "https://lichess.org/" + game.id());
            Integer duration = game.createdAt() == null || game.lastMoveAt() == null ? null
                    : (int) Duration.between(game.createdAt(), game.lastMoveAt()).toSeconds();
            return new Match("lichess:" + game.id(), game.createdAt(), game.lastMoveAt(), result, duration,
                    MatchSummaries.summary(ProviderKey.CHESS, result, detail), detail);
        }
    }

    private static void putIfPresent(Map<String, Object> detail, String key, Object value) {
        if (value != null) {
            detail.put(key, value);
        }
    }

    private static void blizzard(BlizzardStats stats, Map<String, Achievement> unlocked,
                                 Map<String, StatValue> values) {
        if (stats.wow() != null) {
            BlizzardStats.WowStats wow = stats.wow();
            ReaderSupport.put(values, ProviderKey.BLIZZARD, "level", wow.level());
            ReaderSupport.put(values, ProviderKey.BLIZZARD, "equippedItemLevel", wow.equippedItemLevel());
            ReaderSupport.put(values, ProviderKey.BLIZZARD, "mythicRating", wow.mythicRating());
            ReaderSupport.put(values, ProviderKey.BLIZZARD, "achievementPoints", wow.achievementPoints());
            unlocked.putAll(ReaderSupport.unlocked(wow.recentAchievements()));
        }
        if (stats.sc2() != null) {
            ReaderSupport.put(values, ProviderKey.BLIZZARD, "achievementPoints", stats.sc2().achievementPoints());
        }
        if (stats.d3() != null) {
            ReaderSupport.put(values, ProviderKey.BLIZZARD, "paragonLevel", stats.d3().paragonLevel());
        }
    }

    private static void bungie(BungieStats stats, Map<String, Achievement> unlocked, Map<String, StatValue> values) {
        BungieStats.Destiny2Stats d2 = stats.destiny2();
        if (d2 != null) {
            ReaderSupport.put(values, ProviderKey.BUNGIE, "guardianRank", d2.guardianRank());
            ReaderSupport.put(values, ProviderKey.BUNGIE, "triumphScore", d2.triumphScore());
            if (d2.character() != null) {
                ReaderSupport.put(values, ProviderKey.BUNGIE, "light", d2.character().light());
            }
        }
    }

    private static void riot(RiotStats stats, Map<String, Achievement> unlocked, Map<String, StatValue> values) {
        BiConsumer<String, RiotStats.Rank> rank = (key, value) -> {
            if (value != null && value.tier() != null) {
                String division = value.division() == null ? "" : " " + value.division();
                values.put(key, new StatValue(NotableStats.name(ProviderKey.RIOT, key), null,
                        value.tier() + division + " · " + value.leaguePoints() + " LP"));
            }
        };
        if (stats.lol() != null && stats.lol().ranked() != null) {
            rank.accept("solo", stats.lol().ranked().solo());
            rank.accept("flex", stats.lol().ranked().flex());
        }
        if (stats.tft() != null) {
            rank.accept("tft", stats.tft().rank());
        }
    }

    private static void faceit(FaceitStats stats, Map<String, Achievement> unlocked, Map<String, StatValue> values) {
        if (stats.cs2() != null) {
            ReaderSupport.put(values, ProviderKey.FACEIT, "elo", stats.cs2().elo());
            ReaderSupport.put(values, ProviderKey.FACEIT, "skillLevel", stats.cs2().skillLevel());
        }
    }

    private static void chess(ChessStats stats, Map<String, Achievement> unlocked, Map<String, StatValue> values) {
        if (stats.chesscom() != null) {
            ratings(values, "chesscom.", stats.chesscom().ratings());
        }
        if (stats.lichess() != null) {
            ratings(values, "lichess.", stats.lichess().ratings());
        }
    }

    private static void ratings(Map<String, StatValue> values, String prefix, Map<String, ChessRating> ratings) {
        if (ratings != null) {
            ratings.forEach((cadence, rating) -> {
                if (rating != null) {
                    ReaderSupport.put(values, ProviderKey.CHESS, prefix + cadence, rating.rating());
                }
            });
        }
    }

    private static void osu(OsuStats stats, Map<String, Achievement> unlocked, Map<String, StatValue> values) {
        if (stats.osu() != null) {
            ReaderSupport.put(values, ProviderKey.OSU, "pp", stats.osu().pp());
            ReaderSupport.put(values, ProviderKey.OSU, "globalRank", stats.osu().globalRank());
        }
    }

    private static void hypixel(HypixelStats stats, Map<String, Achievement> unlocked,
                                Map<String, StatValue> values) {
        if (stats.network() != null) {
            ReaderSupport.put(values, ProviderKey.HYPIXEL, "networkLevel", stats.network().level());
        }
        if (stats.bedwars() != null) {
            ReaderSupport.put(values, ProviderKey.HYPIXEL, "bedwarsStars", stats.bedwars().stars());
        }
        if (stats.skywars() != null) {
            ReaderSupport.put(values, ProviderKey.HYPIXEL, "skywarsStars", stats.skywars().stars());
        }
    }

    private static void supercell(SupercellStats stats, Map<String, Achievement> unlocked,
                                  Map<String, StatValue> values) {
        Integer trophies = stats.clashOfClans() != null ? Integer.valueOf(stats.clashOfClans().trophies())
                : stats.clashRoyale() != null ? Integer.valueOf(stats.clashRoyale().trophies())
                : stats.brawlStars() != null ? Integer.valueOf(stats.brawlStars().trophies()) : null;
        ReaderSupport.put(values, ProviderKey.SUPERCELL, "trophies", trophies);
    }
}
