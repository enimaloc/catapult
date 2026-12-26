package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.admin.AdminDropsDto;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** How the drops tab's header colours the age of the list catapult-api holds. */
class AdminDropsFreshnessTest {

    private static final Instant NOW = Instant.parse("2026-12-26T12:00:00Z");

    private static AdminDropsDto readAgo(Duration age, boolean stale) {
        return new AdminDropsDto(List.of(), NOW.minus(age), stale, null, null);
    }

    @Test
    void neverRead() {
        assertThat(AdminDropsFreshness.of(new AdminDropsDto(List.of(), null, true, null, null), NOW))
                .isEqualTo(AdminDropsFreshness.NEVER);
    }

    @Test
    void stale_asCatapultApiSays() {
        assertThat(AdminDropsFreshness.of(readAgo(Duration.ofHours(3), true), NOW)).isEqualTo(AdminDropsFreshness.STALE);
    }

    @Test
    void justRead_isFresh() {
        assertThat(AdminDropsFreshness.of(readAgo(Duration.ofMinutes(1), false), NOW)).isEqualTo(AdminDropsFreshness.FRESH);
    }

    @Test
    void manyMissedRefreshes_isLate() {
        assertThat(AdminDropsFreshness.of(readAgo(Duration.ofMinutes(119), false), NOW))
                .isEqualTo(AdminDropsFreshness.LATE);
    }
}
