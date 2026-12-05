package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.enrichment.FetchBudget;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStats;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStatsService;
import fr.enimaloc.catapult.service.enrichment.bungie.BungieStats;
import fr.enimaloc.catapult.service.enrichment.bungie.BungieStatsService;
import fr.enimaloc.catapult.service.enrichment.chess.ChessRating;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStats;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStatsService;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStats;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStatsService;
import fr.enimaloc.catapult.service.enrichment.hypixel.HypixelStats;
import fr.enimaloc.catapult.service.enrichment.hypixel.HypixelStatsService;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * The publishers' readers (Blizzard, Bungie, Riot, FACEIT, chess, osu!, Hypixel, Supercell): their stats only
 * move at the end of a match, so they are read through their services and caches (2 to 10 minutes). Riot's finished
 * matches are read straight from Riot, within the poller's share of the Riot pool.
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
        add(new Reader<FaceitStats>(ProviderKey.FACEIT, FaceitStats::status,
                (game, igdbId) -> faceit.gameOf(game, igdbId).isPresent(),
                (target, user) -> faceit.forDetected(user, target.game(), target.igdbId(), FetchBudget.UNLIMITED),
                PublisherReaders::faceit));
        add(new Reader<ChessStats>(ProviderKey.CHESS, ChessStats::status, PublisherGames::chess,
                (target, user) -> chess.forDetected(user, target.game(), target.igdbId(), FetchBudget.UNLIMITED),
                PublisherReaders::chess));
        add(new Reader<OsuStats>(ProviderKey.OSU, OsuStats::status,
                (game, igdbId) -> PublisherGames.osu(igdbId).isPresent(),
                (target, user) -> osu.forDetected(user, target.igdbId(), FetchBudget.UNLIMITED),
                PublisherReaders::osu));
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
                return new ReadResult.Ok(new Snapshot(unlocked, values));
            });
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
        private final Clock clock;
        /**
         * How long a rank read again beats the cached one: the league cache's lifetime, after which the cached rank
         * is at least as recent (and saw the games played meanwhile, off stream too).
         */
        static final Duration LAST_READ_VALID = Duration.ofMinutes(10);

        /** A rank read again, on the ladder ({@link #ladder}), and when. */
        private record Read(int ladder, Instant at) {
        }

        /** The last rank read again, by member and queue. */
        private final Map<String, Read> lastRead = new ConcurrentHashMap<>();

        RiotReader(RiotStatsService riot, PollerShare share, Clock clock) {
            super(ProviderKey.RIOT, RiotStats::status, (game, igdbId) -> riot.gameOf(igdbId).isPresent(),
                    (target, user) -> riot.forDetected(user, target.igdbId(), Locale.FRANCE, FetchBudget.UNLIMITED),
                    PublisherReaders::riot);
            this.riot = riot;
            this.share = share;
            this.clock = clock;
        }

        @Override
        public boolean producesMatches() {
            return true;
        }

        @Override
        public ReadResult read(UserAccount user, Resolved target, Set<String> ruleStats, boolean matches) {
            ReadResult ranks = super.read(user, target, ruleStats, matches);
            if (!matches || !(ranks instanceof ReadResult.Ok ok)) {
                return ranks;
            }
            // Matches wanted but the poller's share spent, or Riot failing: the whole reading is skipped, so that the
            // reference keeps the matches already seen and a new one comes with the next reading
            return ReaderSupport.guarded(provider(), () -> {
                List<Match> found = riot.matches(user, target.igdbId(),
                                ReaderSupport.share(share, PollerShare.Pool.RIOT))
                        .orElse(List.of()).stream().map(RiotReader::match).toList();
                return new ReadResult.Ok(new Snapshot(ok.snapshot().unlocked(), ok.snapshot().stats(), found));
            });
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
            String memo = user.getId() + ":" + queueType;
            Instant now = clock.instant();
            Read last = lastRead.get(memo);
            Integer before = last != null && now.isBefore(last.at().plus(LAST_READ_VALID)) ? last.ladder()
                    : cached(user, target, queueType);
            lastRead.put(memo, new Read(after, now));
            if (before == null || before.equals(after)) {
                return Optional.empty();
            }
            int delta = after - before;
            // A League of Legends change against the result is another match's (or a decay): not this one's
            if (game == RiotGame.LOL && ("win".equals(match.result()) ? delta < 0 : delta > 0)) {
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
