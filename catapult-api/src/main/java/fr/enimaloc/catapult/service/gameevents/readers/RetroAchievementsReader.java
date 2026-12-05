package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.enrichment.FetchBudget;
import fr.enimaloc.catapult.service.enrichment.rastats.RetroAchievementsStatsService;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.PlatformStats;
import fr.enimaloc.catapult.service.gameevents.PollerShare;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.Snapshot;
import fr.enimaloc.catapult.service.gameevents.StatValue;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** RetroAchievements: the game's achievements and points straight from RetroAchievements. */
@Component
public class RetroAchievementsReader implements StatsReader {

    private final RetroAchievementsStatsService ra;
    private final PollerShare share;

    public RetroAchievementsReader(RetroAchievementsStatsService ra, PollerShare share) {
        this.ra = ra;
        this.share = share;
    }

    @Override
    public ProviderKey provider() {
        return ProviderKey.RETROACHIEVEMENTS;
    }

    @Override
    public boolean producesAchievements() {
        return true;
    }

    /** An emulated game is never detected by a store or a console: the member sets it by hand. */
    @Override
    public boolean covers(DetectedGame game, String igdbId) {
        return game.getSourceType() == GameBinding.SourceType.MANUAL;
    }

    @Override
    public Optional<Resolved> resolve(UserAccount user, DetectedGame game, String igdbId) {
        try {
            // Chosen by an admin for a game detected elsewhere (an emulator's app): played as a game set by hand,
            // whose RetroAchievements game is the one played now when its name matches none
            DetectedGame played = covers(game, igdbId) ? game
                    : new DetectedGame(game.getSourceId(), GameBinding.SourceType.MANUAL, game.getSourceName());
            return ra.resolveGame(user, played, game.getSourceName(), FetchBudget.UNLIMITED)
                    .map(id -> new Resolved(ProviderKey.RETROACHIEVEMENTS, String.valueOf(id)));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    @Override
    public ReadResult read(UserAccount user, Resolved target, Set<String> ruleStats, boolean matches) {
        return ReaderSupport.guarded(provider(), () -> {
            Optional<PlatformStats> game = ra.freshGame(user, Integer.parseInt(target.targetId()),
                    ReaderSupport.share(share, PollerShare.Pool.RETROACHIEVEMENTS));
            if (game.isEmpty()) {
                return new ReadResult.Skipped("absent");
            }
            Map<String, StatValue> stats = new LinkedHashMap<>();
            Map<String, Object> extra = game.get().extra() == null ? Map.of() : game.get().extra();
            for (String key : new String[]{"points", "hardcorePoints"}) {
                if (extra.get(key) instanceof Number number) {
                    ReaderSupport.put(stats, ProviderKey.RETROACHIEVEMENTS, key, number);
                }
            }
            return new ReadResult.Ok(new Snapshot(ReaderSupport.unlocked(game.get().all()), stats));
        });
    }
}
