package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamFresh;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamStatsService;
import fr.enimaloc.catapult.service.gameevents.PollerShare;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.Snapshot;
import fr.enimaloc.catapult.service.gameevents.StatValue;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Steam: achievements and the per-game stats the rules follow, straight from Steam. */
@Component
public class SteamReader implements StatsReader {

    private final SteamStatsService steam;
    private final IgdbService igdb;
    private final PollerShare share;

    public SteamReader(SteamStatsService steam, IgdbService igdb, PollerShare share) {
        this.igdb = igdb;
        this.steam = steam;
        this.share = share;
    }

    @Override
    public ProviderKey provider() {
        return ProviderKey.STEAM;
    }

    @Override
    public boolean producesAchievements() {
        return true;
    }

    @Override
    public boolean covers(DetectedGame game, String igdbId) {
        return game.getSourceType() == GameBinding.SourceType.STEAM;
    }

    /** The detected Steam app; for a game detected elsewhere (an admin's choice), IGDB's Steam app of it. */
    @Override
    public Optional<Resolved> resolve(UserAccount user, DetectedGame game, String igdbId) {
        if (user.getSteamId() == null || user.getSteamId().isBlank()) {
            return Optional.empty();
        }
        Optional<String> appId = covers(game, igdbId)
                ? Optional.ofNullable(game.getSourceId())
                : Optional.ofNullable(igdbId).flatMap(id -> igdb.findExternalUid(id, GameBinding.SourceType.STEAM));
        return appId.filter(id -> !id.isBlank()).map(id -> new Resolved(ProviderKey.STEAM, id));
    }

    @Override
    public ReadResult read(UserAccount user, Resolved target, Set<String> ruleStats, boolean matches) {
        return ReaderSupport.guarded(provider(), () -> {
            Optional<SteamFresh> fresh = steam.fresh(user, target.targetId(), Locale.FRANCE, ruleStats,
                    ReaderSupport.share(share, PollerShare.Pool.STEAM_POOL));
            if (fresh.isEmpty()) {
                return new ReadResult.Skipped("absent");
            }
            Map<String, Achievement> unlocked = ReaderSupport.unlocked(fresh.get().unlocked());
            Map<String, StatValue> stats = new LinkedHashMap<>();
            ReaderSupport.put(stats, ProviderKey.STEAM, "achievements", unlocked.size());
            fresh.get().stats().forEach((key, value) ->
                    stats.put(key, StatValue.of(fresh.get().statNames().getOrDefault(key, key), value)));
            return new ReadResult.Ok(new Snapshot(unlocked, stats));
        });
    }
}
