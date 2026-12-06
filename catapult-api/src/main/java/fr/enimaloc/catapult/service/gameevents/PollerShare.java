package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.getter.riot.RiotApiKeyRotator;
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

    /**
     * The quotas the poller shares. A member's own Steam key is not one. RIOT is the configured two-minute limit of a
     * Riot key times the keys of the pool not refused now; FACEIT and OSU are the application's own limits (an hour
     * of FACEIT calls whatever the key, a minute of osu! calls whatever the member's token).
     */
    public enum Pool { RETROACHIEVEMENTS, STEAM_POOL, RIOT, FACEIT, OSU }

    private static final Duration MINUTE = Duration.ofMinutes(1);
    private static final Duration TWO_MINUTES = Duration.ofMinutes(2);
    private static final Duration HOUR = Duration.ofHours(1);

    private final GameEventsProperties properties;
    private final IntSupplier raPerMinute;
    private final IntSupplier steamPoolPerWindow;
    private final Duration steamWindow;
    private final IntSupplier riotPerTwoMinutes;
    private final IntSupplier faceitPerHour;
    private final IntSupplier osuPerMinute;
    private final Clock clock;
    private final Map<Pool, Deque<Instant>> calls = new EnumMap<>(Pool.class);

    @Autowired
    public PollerShare(GameEventsProperties properties, EnrichmentProperties enrichment,
                       ObjectProvider<SteamRateLimiter> steamLimiter, ObjectProvider<SteamApiKeyRotator> steamKeys,
                       ObjectProvider<RiotApiKeyRotator> riotKeys) {
        this(properties, () -> enrichment.getRetroachievements().getPerMinute(),
                () -> {
                    SteamRateLimiter limiter = steamLimiter.getIfAvailable();
                    SteamApiKeyRotator keys = steamKeys.getIfAvailable();
                    return limiter == null || keys == null ? 0 : limiter.permitsPerWindow() * keys.keyCount();
                },
                steamLimiter.getIfAvailable() == null ? Duration.ofSeconds(5)
                        : Duration.ofMillis(steamLimiter.getIfAvailable().windowMs()),
                () -> {
                    RiotApiKeyRotator keys = riotKeys.getIfAvailable();
                    return keys == null ? 0 : enrichment.getRiot().getPerTwoMinutes() * keys.availableKeyCount();
                },
                () -> enrichment.getFaceit().getPerHour(), enrichment::osuPerMinute, Clock.systemUTC());
    }

    PollerShare(GameEventsProperties properties, IntSupplier raPerMinute, IntSupplier steamPoolPerWindow,
                Duration steamWindow, IntSupplier riotPerTwoMinutes, IntSupplier faceitPerHour,
                IntSupplier osuPerMinute, Clock clock) {
        this.properties = properties;
        this.raPerMinute = raPerMinute;
        this.steamPoolPerWindow = steamPoolPerWindow;
        this.steamWindow = steamWindow;
        this.riotPerTwoMinutes = riotPerTwoMinutes;
        this.faceitPerHour = faceitPerHour;
        this.osuPerMinute = osuPerMinute;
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
            case RIOT -> riotPerTwoMinutes.getAsInt();
            case FACEIT -> faceitPerHour.getAsInt();
            case OSU -> osuPerMinute.getAsInt();
        });
        Duration window = switch (pool) {
            case RETROACHIEVEMENTS, OSU -> MINUTE;
            case STEAM_POOL -> steamWindow;
            case RIOT -> TWO_MINUTES;
            case FACEIT -> HOUR;
        };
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
