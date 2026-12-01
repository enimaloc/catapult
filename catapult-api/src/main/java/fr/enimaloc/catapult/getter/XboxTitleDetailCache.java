package fr.enimaloc.catapult.getter;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Titlehub details by titleId: a title's type and Store Product ID depend neither on the member nor on the moment,
 * so one answer serves every member for a day. Only answers naming a type are kept: a failed or empty answer is
 * asked again on the next cycle.
 */
@Component
@ConditionalOnBooleanProperty("xbox.enabled")
public class XboxTitleDetailCache {

    static final Duration TTL = Duration.ofHours(24);
    static final int MAX_ENTRIES = 5000;

    private final Clock clock;
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    @Autowired
    public XboxTitleDetailCache() {
        this(Clock.systemUTC());
    }

    public XboxTitleDetailCache(Clock clock) {
        this.clock = clock;
    }

    Optional<XboxTitleDetail> get(String titleId) {
        Entry entry = entries.get(titleId);
        if (entry == null) {
            return Optional.empty();
        }
        if (expired(entry, clock.instant())) {
            entries.remove(titleId, entry);
            return Optional.empty();
        }
        return Optional.of(entry.detail());
    }

    void put(String titleId, XboxTitleDetail detail) {
        if (detail == null || detail.type() == null) {
            return;
        }
        Instant now = clock.instant();
        if (entries.size() >= MAX_ENTRIES && !entries.containsKey(titleId)) {
            makeRoom(now);
        }
        entries.put(titleId, new Entry(detail, now));
    }

    int size() {
        return entries.size();
    }

    /** Drops the expired entries, then the oldest one if the cache is still full. */
    private synchronized void makeRoom(Instant now) {
        entries.values().removeIf(entry -> expired(entry, now));
        if (entries.size() >= MAX_ENTRIES) {
            entries.entrySet().stream()
                .min(Comparator.comparing(e -> e.getValue().storedAt()))
                .ifPresent(oldest -> entries.remove(oldest.getKey(), oldest.getValue()));
        }
    }

    private static boolean expired(Entry entry, Instant now) {
        return !entry.storedAt().plus(TTL).isAfter(now);
    }

    private record Entry(XboxTitleDetail detail, Instant storedAt) {}
}
