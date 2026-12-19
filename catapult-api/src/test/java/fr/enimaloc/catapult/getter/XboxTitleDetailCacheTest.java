package fr.enimaloc.catapult.getter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class XboxTitleDetailCacheTest {

    private MutableClock clock;
    private XboxTitleDetailCache cache;

    @BeforeEach
    void setup() {
        clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));
        cache = new XboxTitleDetailCache(clock);
    }

    @Test
    void putThenGetReturnsDetail() {
        XboxTitleDetail detail = new XboxTitleDetail("Game", Optional.of("9NBLGGH"));
        cache.put("123", detail);

        assertThat(cache.get("123")).contains(detail);
    }

    @Test
    void emptyDetailIsNotCached() {
        cache.put("123", XboxTitleDetail.EMPTY);
        cache.put("456", new XboxTitleDetail(null, Optional.of("9NBLGGH")));

        assertThat(cache.get("123")).isEmpty();
        assertThat(cache.get("456")).isEmpty();
    }

    @Test
    void entryExpiresAfter24Hours() {
        cache.put("123", new XboxTitleDetail("Game", Optional.empty()));

        clock.advance(Duration.ofHours(23).plusMinutes(59));
        assertThat(cache.get("123")).isPresent();

        clock.advance(Duration.ofMinutes(1).plusSeconds(1));
        assertThat(cache.get("123")).isEmpty();
    }

    @Test
    void boundedTo5000Entries() {
        for (int i = 0; i <= 5000; i++) {
            cache.put(String.valueOf(i), new XboxTitleDetail("Game", Optional.empty()));
        }

        assertThat(cache.size()).isLessThanOrEqualTo(5000);
        assertThat(cache.get("5000")).isPresent();
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
