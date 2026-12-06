package fr.enimaloc.catapult.service.gameevents;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

class PollerShareTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-03T20:00:00Z"));
    private final AtomicInteger keys = new AtomicInteger(4);
    private final AtomicInteger riotKeys = new AtomicInteger(2);

    private PollerShare share(double ratio) {
        GameEventsProperties properties = new GameEventsProperties();
        properties.setPollerShare(ratio);
        return new PollerShare(properties, () -> 30, () -> 3 * keys.get(), Duration.ofSeconds(5),
                () -> 10 * riotKeys.get(), () -> 100, () -> 50, clock);
    }

    @Test
    void raShareIsHalfOfGlobal() {
        PollerShare share = share(0.5);

        for (int i = 0; i < 15; i++) {
            assertThat(share.tryAcquire(PollerShare.Pool.RETROACHIEVEMENTS)).as("call %d", i).isTrue();
        }
        assertThat(share.tryAcquire(PollerShare.Pool.RETROACHIEVEMENTS)).isFalse();

        clock.advance(Duration.ofSeconds(61));
        assertThat(share.tryAcquire(PollerShare.Pool.RETROACHIEVEMENTS)).isTrue();
    }

    @Test
    void steamShareScalesWithKeys() {
        PollerShare share = share(0.5);

        for (int i = 0; i < 6; i++) {
            assertThat(share.tryAcquire(PollerShare.Pool.STEAM_POOL)).isTrue();
        }
        assertThat(share.tryAcquire(PollerShare.Pool.STEAM_POOL)).isFalse();
        clock.advance(Duration.ofSeconds(6));
        assertThat(share.tryAcquire(PollerShare.Pool.STEAM_POOL)).isTrue();
    }

    @Test
    void noSteamKeyRefuses() {
        keys.set(0);
        assertThat(share(0.5).tryAcquire(PollerShare.Pool.STEAM_POOL)).isFalse();
    }

    @Test
    void poolsAreIndependent() {
        PollerShare share = share(0.5);
        for (int i = 0; i < 6; i++) {
            share.tryAcquire(PollerShare.Pool.STEAM_POOL);
        }
        assertThat(share.tryAcquire(PollerShare.Pool.RETROACHIEVEMENTS)).isTrue();
    }

    @Test
    void riotShareIsHalfOfEveryKeysTwoMinutes() {
        PollerShare share = share(0.5);

        for (int i = 0; i < 10; i++) {
            assertThat(share.tryAcquire(PollerShare.Pool.RIOT)).as("call %d", i).isTrue();
        }
        assertThat(share.tryAcquire(PollerShare.Pool.RIOT)).isFalse();

        clock.advance(Duration.ofSeconds(119));
        assertThat(share.tryAcquire(PollerShare.Pool.RIOT)).isFalse();
        clock.advance(Duration.ofSeconds(2));
        assertThat(share.tryAcquire(PollerShare.Pool.RIOT)).isTrue();
    }

    @Test
    void noRiotKeyRefuses() {
        riotKeys.set(0);
        assertThat(share(0.5).tryAcquire(PollerShare.Pool.RIOT)).isFalse();
    }

    static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void faceitShareIsHalfOfTheHourlyLimit() {
        PollerShare share = share(0.5);

        for (int i = 0; i < 50; i++) {
            assertThat(share.tryAcquire(PollerShare.Pool.FACEIT)).as("call %d", i).isTrue();
        }
        assertThat(share.tryAcquire(PollerShare.Pool.FACEIT)).isFalse();
        clock.advance(Duration.ofMinutes(59));
        assertThat(share.tryAcquire(PollerShare.Pool.FACEIT)).isFalse();
        clock.advance(Duration.ofMinutes(2));
        assertThat(share.tryAcquire(PollerShare.Pool.FACEIT)).isTrue();
    }

    @Test
    void osuShareIsHalfOfTheMinuteLimit() {
        PollerShare share = share(0.5);

        for (int i = 0; i < 25; i++) {
            assertThat(share.tryAcquire(PollerShare.Pool.OSU)).as("call %d", i).isTrue();
        }
        assertThat(share.tryAcquire(PollerShare.Pool.OSU)).isFalse();
        clock.advance(Duration.ofSeconds(61));
        assertThat(share.tryAcquire(PollerShare.Pool.OSU)).isTrue();
    }
}
