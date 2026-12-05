package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.enrichment.FetchBudget;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.enrichment.xboxstats.XboxStatsService;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.Snapshot;
import fr.enimaloc.catapult.service.gameevents.StatValue;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Xbox: the title's achievements straight from Xbox, and the gamerscore they make. */
@Component
public class XboxReader implements StatsReader {

    private final XboxStatsService xbox;
    private final IgdbService igdb;

    public XboxReader(XboxStatsService xbox, IgdbService igdb) {
        this.xbox = xbox;
        this.igdb = igdb;
    }

    @Override
    public ProviderKey provider() {
        return ProviderKey.XBOX;
    }

    @Override
    public boolean producesAchievements() {
        return true;
    }

    @Override
    public boolean covers(DetectedGame game, String igdbId) {
        return game.getSourceType() == GameBinding.SourceType.XBOX;
    }

    @Override
    public Optional<Resolved> resolve(UserAccount user, DetectedGame game, String igdbId) {
        Optional<String> storeId = igdbId == null ? Optional.empty()
                : igdb.findExternalUid(igdbId, GameBinding.SourceType.XBOX);
        try {
            return xbox.resolveTitle(user, game, storeId, game.getSourceName(), Locale.FRANCE, FetchBudget.UNLIMITED)
                    .map(id -> new Resolved(ProviderKey.XBOX, id));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    @Override
    public ReadResult read(UserAccount user, Resolved target, Set<String> ruleStats, boolean matches) {
        return ReaderSupport.guarded(provider(), () -> {
            Optional<List<Achievement>> all = xbox.freshAchievements(user, target.targetId(), Locale.FRANCE);
            if (all.isEmpty()) {
                return new ReadResult.Skipped("absent");
            }
            Map<String, Achievement> unlocked = ReaderSupport.unlocked(all.get());
            int gamerscore = unlocked.values().stream().mapToInt(a -> a.points() == null ? 0 : a.points()).sum();
            Map<String, StatValue> stats = new LinkedHashMap<>();
            ReaderSupport.put(stats, ProviderKey.XBOX, "gamerscore", gamerscore);
            return new ReadResult.Ok(new Snapshot(unlocked, stats));
        });
    }
}
