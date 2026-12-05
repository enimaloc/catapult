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
import fr.enimaloc.catapult.service.enrichment.riot.RiotStats;
import fr.enimaloc.catapult.service.enrichment.riot.RiotStatsService;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Status;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellStats;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellStatsService;
import fr.enimaloc.catapult.service.gameevents.NotableStats;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.Snapshot;
import fr.enimaloc.catapult.service.gameevents.StatValue;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.Function;

/**
 * The publishers' readers (Blizzard, Bungie, Riot, FACEIT, chess, osu!, Hypixel, Supercell): their stats only
 * move at the end of a match, so they are read through their services and caches (2 to 10 minutes).
 */
@Component
public class PublisherReaders {

    private final Map<ProviderKey, StatsReader> readers = new LinkedHashMap<>();

    public PublisherReaders(BlizzardStatsService blizzard, BungieStatsService bungie, RiotStatsService riot,
                            FaceitStatsService faceit, ChessStatsService chess, OsuStatsService osu,
                            HypixelStatsService hypixel, SupercellStatsService supercell) {
        add(new Reader<BlizzardStats>(ProviderKey.BLIZZARD, BlizzardStats::status,
                (game, igdbId) -> PublisherGames.blizzard(game, igdbId).isPresent()
                        || PublisherGames.isBlizzardVariant(game),
                (target, user) -> blizzard.forDetected(user, target.game(), target.igdbId(), Locale.FRANCE,
                        FetchBudget.UNLIMITED), PublisherReaders::blizzard));
        add(new Reader<BungieStats>(ProviderKey.BUNGIE, BungieStats::status,
                (game, igdbId) -> PublisherGames.bungie(igdbId).isPresent(),
                (target, user) -> bungie.forDetected(user, target.igdbId(), Locale.FRANCE, FetchBudget.UNLIMITED),
                PublisherReaders::bungie));
        add(new Reader<RiotStats>(ProviderKey.RIOT, RiotStats::status,
                (game, igdbId) -> riot.gameOf(igdbId).isPresent(),
                (target, user) -> riot.forDetected(user, target.igdbId(), Locale.FRANCE, FetchBudget.UNLIMITED),
                PublisherReaders::riot));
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

    private static final class Reader<T> implements StatsReader {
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
        public ReadResult read(UserAccount user, Resolved target, Set<String> ruleStats) {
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
