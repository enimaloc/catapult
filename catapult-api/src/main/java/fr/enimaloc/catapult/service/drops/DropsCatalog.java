package fr.enimaloc.catapult.service.drops;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

/**
 * The running Twitch drops campaigns, kept in memory: refreshed from ttvdrops every {@code drops.refresh-ms}, read
 * without any call. A failed refresh keeps the last list, trusted for {@code drops.max-age-ms} (2 hours); older, or
 * never read, nothing is running.
 */
@Slf4j
@Service
public class DropsCatalog {

    private record Snapshot(List<DropCampaign> campaigns, Instant fetchedAt) {}

    /** What an on-demand refresh did: read {@code count} campaigns, failed (the last list kept), or another ran. */
    public sealed interface RefreshOutcome {
        record Refreshed(int count, Instant at) implements RefreshOutcome {}
        record Failed(String message, Instant at) implements RefreshOutcome {}
        record Busy() implements RefreshOutcome {}
    }

    /**
     * The catalog as the admin sees it: the last list read even when too old to be served ({@code stale}, also when
     * never read: {@code fetchedAt} null), soonest end first, and the last refresh failure since a success.
     */
    public record AdminView(List<DropCampaign> campaigns, Instant fetchedAt, boolean stale, String lastError,
                            Instant lastErrorAt) {}

    private record Failure(String message, Instant at) {}

    private final TtvDropsClient client;
    private final Clock clock;
    private final boolean refreshEnabled;
    private final Duration maxAge;
    private final ReentrantLock refreshing = new ReentrantLock();
    private volatile Snapshot snapshot;
    private volatile Failure lastFailure;

    @Autowired
    public DropsCatalog(TtvDropsClient client,
                        @Value("${drops.refresh-enabled:true}") boolean refreshEnabled,
                        @Value("${drops.max-age-ms:7200000}") long maxAgeMs) {
        this(client, Clock.systemUTC(), refreshEnabled, Duration.ofMillis(maxAgeMs));
    }

    DropsCatalog(TtvDropsClient client, Clock clock, boolean refreshEnabled, Duration maxAge) {
        this.client = client;
        this.clock = clock;
        this.refreshEnabled = refreshEnabled;
        this.maxAge = maxAge;
    }

    @Scheduled(fixedDelayString = "${drops.refresh-ms:900000}", initialDelayString = "${drops.initial-delay-ms:0}")
    public void refresh() {
        if (!refreshEnabled) return;
        refreshNow();
    }

    /**
     * Reads the campaigns now, whatever {@code drops.refresh-enabled} says (the admin's diagnosis); one at a time: a
     * refresh already running makes this one {@link RefreshOutcome.Busy}. A failure keeps the last list.
     */
    public RefreshOutcome refreshNow() {
        if (!refreshing.tryLock()) return new RefreshOutcome.Busy();
        try {
            List<DropCampaign> campaigns = List.copyOf(client.activeCampaigns());
            Instant at = clock.instant();
            snapshot = new Snapshot(campaigns, at);
            lastFailure = null;
            log.debug("[Drops] {} running campaigns read from ttvdrops", campaigns.size());
            return new RefreshOutcome.Refreshed(campaigns.size(), at);
        } catch (RuntimeException e) {
            String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            Failure failure = new Failure(message, clock.instant());
            lastFailure = failure;
            log.warn("[Drops] Could not refresh the campaigns from ttvdrops, keeping the last list: {}", message);
            return new RefreshOutcome.Failed(failure.message(), failure.at());
        } finally {
            refreshing.unlock();
        }
    }

    public AdminView adminView() {
        Snapshot current = snapshot;
        Failure failure = lastFailure;
        List<DropCampaign> campaigns = current == null ? List.of() : current.campaigns().stream()
                .sorted(Comparator.comparing(DropCampaign::endAt, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        return new AdminView(campaigns, current == null ? null : current.fetchedAt(), isStale(current),
                failure == null ? null : failure.message(), failure == null ? null : failure.at());
    }

    /** The campaigns running for the channel ({@code channelTwitchId}, null: unknown) on a category, soonest end first. */
    public List<DropCampaign> runningFor(String channelTwitchId, String categoryId) {
        if (categoryId == null) return List.of();
        Instant now = clock.instant();
        return campaigns().stream()
                .filter(c -> categoryId.equals(c.gameId()) && c.runningFor(channelTwitchId, now))
                .sorted(Comparator.comparing(DropCampaign::endAt))
                .toList();
    }

    /** The categories with a campaign running for the channel. */
    public java.util.Set<String> runningCategoryIds(String channelTwitchId) {
        Instant now = clock.instant();
        return campaigns().stream().filter(c -> c.runningFor(channelTwitchId, now)).map(DropCampaign::gameId)
                .collect(java.util.stream.Collectors.toSet());
    }

    /** For each of {@code categoryIds} with one, the campaign running for the channel that ends the soonest. */
    public Map<String, DropCampaign> firstEndingFor(String channelTwitchId, Collection<String> categoryIds) {
        Map<String, DropCampaign> first = new LinkedHashMap<>();
        for (String categoryId : categoryIds) {
            List<DropCampaign> running = runningFor(channelTwitchId, categoryId);
            if (!running.isEmpty()) first.put(categoryId, running.getFirst());
        }
        return first;
    }

    private List<DropCampaign> campaigns() {
        Snapshot current = snapshot;
        return isStale(current) ? List.of() : current.campaigns();
    }

    private boolean isStale(Snapshot current) {
        return current == null || current.fetchedAt().plus(maxAge).isBefore(clock.instant());
    }
}
