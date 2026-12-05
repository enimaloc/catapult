package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardRegion;
import fr.enimaloc.catapult.service.enrichment.blizzard.WowAchievements;
import fr.enimaloc.catapult.service.enrichment.riot.RiotPlatform;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellGame;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

/** The publishers' simulated accounts progress: a match every 10 minutes, two won then one lost. */
class SimulatedPublisherStatsTest {

    /** A clock the test moves forward. */
    private static final class MovingClock extends Clock {
        private Instant now = Instant.parse("2026-12-04T12:00:00Z");

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    private final MovingClock clock = new MovingClock();

    @Test
    void matchesAreTwoWonThenOneLost() {
        SimulatedMatches matches = new SimulatedMatches(clock);
        assertThat(matches.played()).isZero();

        clock.advance(Duration.ofMinutes(30));

        assertThat(matches.won()).isEqualTo(2);
        assertThat(matches.lost()).isEqualTo(1);
        assertThat(matches.rating(100, 10, 5)).isEqualTo(115);
        assertThat(matches.endOf(3)).isEqualTo(Instant.parse("2026-12-04T12:30:00Z"));
    }

    @Test
    void faceitEloAndLevel() {
        SimulatedFaceitClient faceit = new SimulatedFaceitClient(clock);
        assertThat(faceit.player(SimulatedFaceitClient.PLAYER_ID).cs2().elo()).isEqualTo(1850);
        assertThat(faceit.player(SimulatedFaceitClient.PLAYER_ID).cs2().skillLevel()).isEqualTo(8);

        clock.advance(Duration.ofMinutes(30));
        assertThat(faceit.player(SimulatedFaceitClient.PLAYER_ID).cs2().elo()).isEqualTo(1880);

        clock.advance(Duration.ofHours(6));
        assertThat(faceit.player(SimulatedFaceitClient.PLAYER_ID).cs2().skillLevel()).isEqualTo(10);
    }

    @Test
    void faceitLastMatchFollowsTheSimulatedMatches() {
        SimulatedFaceitClient faceit = new SimulatedFaceitClient(clock);
        var first = faceit.lastMatch(SimulatedFaceitClient.PLAYER_ID, "cs2").orElseThrow();
        assertThat(first.finishedAt()).isBefore(Instant.parse("2026-12-04T12:00:00Z"));

        clock.advance(Duration.ofMinutes(30));

        var third = faceit.lastMatchNow(SimulatedFaceitClient.PLAYER_ID, "cs2").orElseThrow();
        assertThat(third.matchId()).isNotEqualTo(first.matchId());
        assertThat(third.won()).isFalse();
        assertThat(third.finishedAt()).isEqualTo(Instant.parse("2026-12-04T12:30:00Z"));
        assertThat(faceit.lastMatch(SimulatedFaceitClient.PLAYER_ID, "cs2")).contains(third);
        assertThat(faceit.playerNow(SimulatedFaceitClient.PLAYER_ID).cs2().elo()).isEqualTo(1880);

        clock.advance(Duration.ofMinutes(10));
        var fourth = faceit.lastMatchNow(SimulatedFaceitClient.PLAYER_ID, "cs2").orElseThrow();
        assertThat(fourth.matchId()).isNotEqualTo(third.matchId());
        assertThat(fourth.won()).isTrue();
    }

    @Test
    void osuPlaysComeEveryTenMinutes_everyThirdFailed() {
        SimulatedOsuClient osu = new SimulatedOsuClient(clock);
        var before = osu.recentPlays(SimulatedOsuClient.USER_ID, "osu", 5, "t");

        clock.advance(Duration.ofMinutes(30));

        var plays = osu.recentPlays(SimulatedOsuClient.USER_ID, "osu", 5, "t");
        assertThat(plays).hasSize(5);
        assertThat(plays.getFirst().passed()).isFalse();
        assertThat(plays.getFirst().endedAt()).isEqualTo(Instant.parse("2026-12-04T12:30:00Z"));
        assertThat(plays.get(1).passed()).isTrue();
        assertThat(plays).extracting(s -> s.id()).doesNotHaveDuplicates();
        assertThat(plays.subList(3, 5)).isEqualTo(before.subList(0, 2));
        assertThat(osu.recentPlays(SimulatedOsuClient.USER_ID, "osu", 5, "t")).isEqualTo(plays);
        // the passed plays only
        assertThat(osu.recentScores(SimulatedOsuClient.USER_ID, "osu", 5, "t")).allMatch(s -> s.passed())
                .first().extracting(s -> s.endedAt()).isEqualTo(Instant.parse("2026-12-04T12:20:00Z"));
    }

    @Test
    void riotRanksCrossDivisions() {
        SimulatedRiotClient riot = new SimulatedRiotClient(clock);
        RiotPlatform platform = RiotPlatform.values()[0];
        assertThat(riot.lolLeague(platform, "p", "k").getFirst())
                .extracting(e -> e.tier(), e -> e.rank(), e -> e.leaguePoints()).containsExactly("GOLD", "II", 57);

        clock.advance(Duration.ofMinutes(60));

        var solo = riot.lolLeague(platform, "p", "k").getFirst();
        assertThat(solo).extracting(e -> e.tier(), e -> e.rank(), e -> e.leaguePoints(), e -> e.wins())
                .containsExactly("GOLD", "I", 9, 65);
    }

    @Test
    void riotMatchesComeEveryTenMinutesWithStableIdsAndMatchTheLp() {
        SimulatedRiotClient riot = new SimulatedRiotClient(clock);
        RiotPlatform.Cluster europe = RiotPlatform.Cluster.EUROPE;
        assertThat(riot.lolMatchIds(europe, "p", 5, "k")).isEmpty();

        clock.advance(Duration.ofMinutes(30));

        var ids = riot.lolMatchIds(europe, "p", 5, "k");
        assertThat(ids).hasSize(3);
        assertThat(riot.lolMatchIds(europe, "p", 5, "k")).isEqualTo(ids);
        var latest = riot.lolMatch(europe, ids.getFirst(), "p", "k").orElseThrow();
        assertThat(latest.win()).isFalse();
        assertThat(latest.gameEnd()).isEqualTo(Instant.parse("2026-12-04T12:30:00Z"));
        assertThat(latest.queueId()).isEqualTo(420);
        assertThat(riot.lolMatch(europe, ids.get(1), "p", "k").orElseThrow().win()).isTrue();
        assertThat(riot.lolMatch(europe, "SIML_99", "p", "k")).isEmpty();
        // two won (+22 each), one lost (-18): Gold II 57 LP + 26
        assertThat(riot.lolLeague(RiotPlatform.EUW1, "p", "k").getFirst().leaguePoints()).isEqualTo(83);

        clock.advance(Duration.ofMinutes(60));
        assertThat(riot.lolMatchIds(europe, "p", 5, "k")).hasSize(5).doesNotContain(ids.get(2));
        var tftIds = riot.tftMatchIds(europe, "p", 5, "k");
        assertThat(tftIds).hasSize(5);
        assertThat(riot.tftMatch(europe, tftIds.getFirst(), "p", "k").orElseThrow().placement()).isGreaterThan(4);
        assertThat(riot.tftMatch(europe, tftIds.get(1), "p", "k").orElseThrow().placement()).isLessThanOrEqualTo(4);
    }

    @Test
    void osuSupercellChessHypixelBungieAndBlizzardMove() {
        SimulatedOsuClient osu = new SimulatedOsuClient(clock);
        SimulatedSupercellClient supercell = new SimulatedSupercellClient(clock);
        SimulatedChessClient chess = new SimulatedChessClient(clock);
        SimulatedHypixelClient hypixel = new SimulatedHypixelClient(clock);
        SimulatedBungieClient bungie = new SimulatedBungieClient(clock);
        SimulatedBlizzardClient blizzard = new SimulatedBlizzardClient(clock);

        clock.advance(Duration.ofMinutes(30));

        assertThat(osu.me("t").statistics().pp()).isEqualTo(4_341.0);
        assertThat(osu.me("t").statistics().globalRank()).isEqualTo(12_240);
        var coc = supercell.player(SupercellGame.CLASH_OF_CLANS, "#ABC").clashOfClans();
        assertThat(coc.trophies()).isEqualTo(5_240);
        assertThat(coc.bestTrophies()).isEqualTo(5_600);
        assertThat(chess.chesscomStats("someone").modes().get("rapid").rating()).isEqualTo(1_521);
        var player = hypixel.player(SimulatedHypixelClient.uuidOf("someone"));
        assertThat(player.bedWars().stars()).isEqualTo(5);
        assertThat(player.networkExp()).isEqualTo(10_120_000L);
        assertThat(bungie.triumphScore(3, SimulatedBungieClient.DESTINY_ID, "t")).isEqualTo(18_355);
        assertThat(bungie.profile(3, SimulatedBungieClient.DESTINY_ID, "t").characters().getFirst().light())
                .isEqualTo(2011);
        var mage = blizzard.wowCharacter(BlizzardRegion.values()[0], "realm", "simulatedmage", "fr_FR");
        assertThat(mage.mythicRating()).isEqualTo(2_430.0);
        assertThat(mage.achievementPoints()).isEqualTo(28_785);
        WowAchievements feats = blizzard.wowAchievements(BlizzardRegion.values()[0], "realm", "simulatedmage", "fr_FR");
        assertThat(feats.recent()).extracting(WowAchievements.Recent::name)
                .startsWith("Simulated feat 3", "Simulated feat 2", "Simulated feat 1");
    }
}
