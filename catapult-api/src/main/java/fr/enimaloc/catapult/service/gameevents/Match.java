package fr.enimaloc.catapult.service.gameevents;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A finished match as a provider shows it: {@code result} is {@code win}, {@code loss}, {@code draw} or null when
 * unknown; the start and the duration are null when unknown; {@code detail} carries flat provider fields (champion,
 * kda, lpDelta...), in the order they are shown.
 */
public record Match(String id, Instant startedAt, Instant endedAt, String result, Integer durationSeconds,
                    String summary, Map<String, Object> detail) {

    public Match {
        detail = detail == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(detail));
    }

    /** The same match with {@code extra} added to its detail (an entry of {@code extra} wins over the same key). */
    public Match withDetail(Map<String, Object> extra) {
        if (extra.isEmpty()) {
            return this;
        }
        Map<String, Object> merged = new LinkedHashMap<>(detail);
        merged.putAll(extra);
        return new Match(id, startedAt, endedAt, result, durationSeconds, summary, merged);
    }
}
