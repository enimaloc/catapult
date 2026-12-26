package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;

import java.time.Duration;
import java.time.Instant;

/**
 * How the drops tab's header shows the age of the list catapult-api holds (refreshed every 15 minutes, served to the
 * channels for 2 hours): {@code admin.drops.freshness.<name>} and the {@code admin-drops-<name>} class.
 */
public enum AdminDropsFreshness {
    /** Never read since catapult-api started: no channel sees any drop. */
    NEVER,
    /** Too old to be served ({@link AdminDropsDto#stale()}): the channels see no drop although the list exists. */
    STALE,
    /** Still served, but the scheduled refreshes have been failing for a while. */
    LATE,
    /** Read recently. */
    FRESH;

    /** Two missed scheduled refreshes (every 15 minutes): one ttvdrops hiccup alone doesn't turn the header. */
    static final Duration LATE_AFTER = Duration.ofMinutes(30);

    public static AdminDropsFreshness of(AdminDropsDto drops, Instant now) {
        if (drops.fetchedAt() == null) return NEVER;
        if (drops.stale()) return STALE;
        return drops.fetchedAt().plus(LATE_AFTER).isBefore(now) ? LATE : FRESH;
    }

    public String cssClass() {
        return "admin-drops-" + name().toLowerCase(java.util.Locale.ROOT);
    }
}
