package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.getter.steam.SteamApiKeyRotator;
import fr.enimaloc.catapult.getter.steam.SteamRateLimiter;
import fr.enimaloc.catapult.service.enrichment.EnrichmentProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.IntSupplier;

/**
 * The part of a quota shared with interactive reads (the stats card, {@code /api/me}) the poller may take: at most
 * {@code poller-share} of it, so those reads always keep the rest. Asked before the quota's own limiter; a refusal
 * of either skips the reading.
 */
@Component
public class PollerShare {

    /** The quotas the poller shares. A member's own Steam key is not one. */
    public enum Pool { RETROACHIEVEMENTS, STEAM_POOL }

    private static final Duration MINUTE = Duration.ofMinutes(1);

    private final GameEventsProperties properties;
    private final IntSupplier raPerMinute;
    private final IntSupplier steamPoolPerWindow;
    private final Duration steamWindow;
    private final Clock clock;
    private final Map<Pool, Deque<Instant>> calls = new EnumMap<>(Pool.class);

    @Autowired
    public PollerShare(GameEventsProperties properties, EnrichmentProperties enrichment,
                       ObjectProvider<SteamRateLimiter> steamLimiter, ObjectProvider<SteamApiKeyRotator> steamKeys) {
        this(properties, () -> enrichment.getRetroachievements().getPerMinute(),
                () -> {
                    SteamRateLimiter limiter = steamLimiter.getIfAvailable();
                    SteamApiKeyRotator keys = steamKeys.getIfAvailable();
                    return limiter == null || keys == null ? 0 : limiter.permitsPerWindow() * keys.keyCount();
                },
                steamLimiter.getIfAvailable() == null ? Duration.ofSeconds(5)
                        : Duration.ofMillis(steamLimiter.getIfAvailable().windowMs()),
                Clock.systemUTC());
    }

    PollerShare(GameEventsProperties properties, IntSupplier raPerMinute, IntSupplier steamPoolPerWindow,
                Duration steamWindow, Clock clock) {
        this.properties = properties;
        this.raPerMinute = raPerMinute;
        this.steamPoolPerWindow = steamPoolPerWindow;
        this.steamWindow = steamWindow;
        this.clock = clock;
        for (Pool pool : Pool.values()) {
            calls.put(pool, new ArrayDeque<>());
        }
    }

    /** Takes one call of the poller's part of {@code pool}; false when that part is used up. */
    public synchronized boolean tryAcquire(Pool pool) {
        int capacity = (int) Math.floor(properties.getPollerShare() * switch (pool) {
            case RETROACHIEVEMENTS -> raPerMinute.getAsInt();
            case STEAM_POOL -> steamPoolPerWindow.getAsInt();
        });
        Duration window = pool == Pool.RETROACHIEVEMENTS ? MINUTE : steamWindow;
        Instant now = clock.instant();
        Deque<Instant> recent = calls.get(pool);
        while (!recent.isEmpty() && !recent.peekFirst().isAfter(now.minus(window))) {
            recent.pollFirst();
        }
        if (recent.size() >= capacity) {
            return false;
        }
        recent.addLast(now);
        return true;
    }
}
