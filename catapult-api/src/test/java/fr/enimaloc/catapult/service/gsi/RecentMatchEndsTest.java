package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.service.gsi.RecentMatchEnds.Source;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RecentMatchEndsTest {

    private static final Instant T0 = Instant.parse("2026-12-07T20:00:00Z");
    private final RecentMatchEnds ends = new RecentMatchEnds();
    private final UUID user = UUID.randomUUID();

    @Test
    void secondSourceWithSameScoreWithin15MinIsDropped() {
        assertThat(ends.claim(Source.GSI, user, 13, 9, T0)).isTrue();
        assertThat(ends.claim(Source.FACEIT, user, 13, 9, T0.plusSeconds(14 * 60))).isFalse();
    }

    @Test
    void differentScoreBothPass() {
        assertThat(ends.claim(Source.GSI, user, 13, 9, T0)).isTrue();
        assertThat(ends.claim(Source.FACEIT, user, 13, 10, T0.plusSeconds(60))).isTrue();
    }

    @Test
    void after15MinBothPass() {
        assertThat(ends.claim(Source.GSI, user, 13, 9, T0)).isTrue();
        assertThat(ends.claim(Source.FACEIT, user, 13, 9, T0.plusSeconds(16 * 60))).isTrue();
    }

    @Test
    void otherMembersAreNotAffected() {
        assertThat(ends.claim(Source.GSI, user, 13, 9, T0)).isTrue();
        assertThat(ends.claim(Source.FACEIT, UUID.randomUUID(), 13, 9, T0)).isTrue();
    }

    @Test
    void aSourceIsNeverDroppedByItself() {
        assertThat(ends.claim(Source.GSI, user, 13, 9, T0)).isTrue();
        assertThat(ends.claim(Source.GSI, user, 13, 9, T0.plusSeconds(60))).isTrue();
    }

    @Test
    void anUnreadableScoreIsNeverDeduplicated() {
        assertThat(ends.claim(Source.GSI, user, "13-9", T0)).isTrue();
        assertThat(ends.claim(Source.FACEIT, user, "n/a", T0)).isTrue();
        assertThat(ends.claim(Source.FACEIT, user, (Object) null, T0)).isTrue();
        assertThat(ends.claim(Source.FACEIT, user, "13-9", T0)).isFalse();
    }
}
