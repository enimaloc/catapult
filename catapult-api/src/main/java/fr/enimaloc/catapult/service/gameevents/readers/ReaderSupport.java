package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.service.enrichment.FetchBudget;
import fr.enimaloc.catapult.service.enrichment.RefusedLocally;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.gameevents.NotableStats;
import fr.enimaloc.catapult.service.gameevents.PollerShare;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.StatValue;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import lombok.extern.slf4j.Slf4j;

import java.time.Duration;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

/** What the readers share: the poller's share as a budget, the unlocked achievements by id, a guarded read. */
@Slf4j
final class ReaderSupport {

    private ReaderSupport() {
    }

    /** The poller's part of {@code pool}, as the services ask a budget before a pooled call. */
    static FetchBudget share(PollerShare share, PollerShare.Pool pool) {
        return new FetchBudget() {
            @Override
            public boolean tryAcquire() {
                return share.tryAcquire(pool);
            }

            @Override
            public Duration retryAfter() {
                return Duration.ofSeconds(5);
            }
        };
    }

    static Map<String, Achievement> unlocked(Collection<Achievement> achievements) {
        Map<String, Achievement> unlocked = new LinkedHashMap<>();
        if (achievements != null) {
            achievements.stream().filter(Achievement::unlocked).filter(a -> a.id() != null)
                    .forEach(a -> unlocked.put(a.id(), a));
        }
        return unlocked;
    }

    /** Puts a followed stat of {@code provider} when it has a value. */
    static void put(Map<String, StatValue> stats, ProviderKey provider, String key, Number value) {
        StatValue stat = StatValue.of(NotableStats.name(provider, key), value);
        if (stat != null) {
            stats.put(key, stat);
        }
    }

    /**
     * Runs one reading: any failure (outage, quota, a key refused) skips it; one refused before any request was sent
     * ({@link RefusedLocally}, itself or a cause) says so, for the poller to try it again at its next tick.
     */
    static ReadResult guarded(ProviderKey provider, Supplier<ReadResult> read) {
        try {
            return read.get();
        } catch (RuntimeException e) {
            log.debug("Game events: {} reading skipped ({})", provider.wire(), e.getClass().getSimpleName());
            return new ReadResult.Skipped(e.getClass().getSimpleName(), refusedLocally(e));
        }
    }

    private static boolean refusedLocally(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof RefusedLocally) {
                return true;
            }
        }
        return false;
    }
}
