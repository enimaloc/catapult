package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.gameevents.GameEvent;
import fr.enimaloc.catapult.service.gameevents.GameEvent.LiveEvent;
import fr.enimaloc.catapult.service.gameevents.GameEvent.MatchEnded;
import fr.enimaloc.catapult.service.gameevents.Match;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

import static fr.enimaloc.catapult.event.outbound.OutboundEventType.*;
import static org.assertj.core.api.Assertions.assertThat;

class Cs2DifferTest {

    private static final String MEMBER = "76561198000000001";
    private static final Instant NOW = Instant.parse("2026-12-07T20:00:00Z");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Cs2Differ differ = new Cs2Differ(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void firstStateIsAReference() {
        assertThat(diff(null, fixture("reference"), MEMBER)).isEmpty();
    }

    @Test
    void twoKillsInOnePayloadGiveTwoNumberedEvents() {
        List<GameEvent> events = diff(fixture("kills-before"), fixture("kills-after"), MEMBER);

        assertThat(types(events)).containsExactly(KILL_SCORED, KILL_SCORED, MULTIKILL_SCORED);
        LiveEvent first = live(events, 0);
        LiveEvent second = live(events, 1);
        assertThat(first.provider()).isEqualTo(ProviderKey.GSI);
        assertThat(first.detail()).containsEntry("roundKill", 2).containsEntry("weapon", "AK-47");
        assertThat(second.detail()).containsEntry("roundKill", 3);
        assertThat(List.of(first.detail().get("headshot"), second.detail().get("headshot")))
                .containsExactlyInAnyOrder(true, false);
        assertThat(List.of(first.summary(), second.summary()))
                .containsExactlyInAnyOrder("Kill à l'AK-47 (headshot)", "Kill à l'AK-47");
        LiveEvent multikill = live(events, 2);
        assertThat(multikill.detail()).containsEntry("kills", 3).containsEntry("label", "3K");
        assertThat(multikill.summary()).isEqualTo("3K dans la manche");
    }

    @Test
    void teamkillDecrementEmitsNothing() {
        assertThat(diff(fixture("kills-after"), fixture("teamkill-after"), MEMBER)).isEmpty();
    }

    @Test
    void spectatedTeammateEmitsNothing() {
        assertThat(diff(fixture("kills-before"), fixture("spectated-after"), MEMBER)).isEmpty();
        assertThat(differ.isOwnPlayer(fixture("spectated-after"), MEMBER)).isFalse();
        assertThat(differ.isOwnPlayer(fixture("kills-after"), MEMBER)).isTrue();
    }

    @Test
    void roundWonAndLost() {
        List<GameEvent> won = diff(fixture("round-before"), fixture("round-won-after"), MEMBER);
        assertThat(types(won)).containsExactly(ROUND_WON);
        assertThat(live(won, 0).detail()).containsEntry("score", "7-5").containsEntry("reason", "elimination")
                .containsEntry("round", 12);
        assertThat(live(won, 0).summary()).isEqualTo("Manche gagnée 7-5 (élimination)");

        List<GameEvent> lost = diff(fixture("round-before"), fixture("round-lost-after"), MEMBER);
        assertThat(types(lost)).containsExactly(ROUND_LOST);
        assertThat(live(lost, 0).detail()).containsEntry("score", "6-6").containsEntry("reason", "elimination");
        assertThat(live(lost, 0).summary()).isEqualTo("Manche perdue 6-6 (élimination)");

        // the same round over twice is told once
        assertThat(diff(fixture("round-won-after"), fixture("round-won-after"), MEMBER)).isEmpty();
    }

    @Test
    void mvpBombAndOpeningKill() {
        List<GameEvent> events = diff(fixture("mvp-bomb-before"), fixture("mvp-bomb-after"), MEMBER);

        assertThat(types(events)).containsExactly(KILL_SCORED, OPENING_KILL, BOMB_PLANTED, MVP_EARNED);
        LiveEvent bomb = live(events, 2);
        assertThat(bomb.detail()).containsEntry("byMember", true).containsEntry("by", "Membre")
                .containsEntry("side", "own");
        assertThat(bomb.summary()).isEqualTo("Tu as posé la bombe");
        assertThat(live(events, 1).summary()).isEqualTo("Premier kill de la manche");
        assertThat(live(events, 3).summary()).isEqualTo("MVP de la manche");
    }

    @Test
    void clutchWon() {
        List<GameEvent> events = diff(fixture("clutch-before"), fixture("clutch-after"), MEMBER);

        assertThat(types(events)).containsExactly(KILL_SCORED, KILL_SCORED, MULTIKILL_SCORED, CLUTCH_WON, ROUND_WON);
        LiveEvent clutch = live(events, 3);
        assertThat(clutch.detail()).containsEntry("against", 2);
        assertThat(clutch.summary()).isEqualTo("Clutch 1 contre 2");
    }

    @Test
    void noAllplayersMeansNoAllplayersEvents() {
        ObjectNode before = (ObjectNode) fixture("clutch-before");
        ObjectNode after = (ObjectNode) fixture("clutch-after");
        before.remove("allplayers");
        after.remove("allplayers");

        assertThat(types(diff(before, after, MEMBER)))
                .containsExactly(KILL_SCORED, KILL_SCORED, MULTIKILL_SCORED, ROUND_WON);

        ObjectNode bombBefore = (ObjectNode) fixture("mvp-bomb-before");
        ObjectNode bombAfter = (ObjectNode) fixture("mvp-bomb-after");
        bombBefore.remove("allplayers");
        bombAfter.remove("allplayers");
        List<GameEvent> bomb = diff(bombBefore, bombAfter, MEMBER);
        assertThat(types(bomb)).containsExactly(KILL_SCORED, BOMB_PLANTED, MVP_EARNED);
        // the member's own name still says who planted
        assertThat(live(bomb, 1).detail()).containsEntry("by", "Membre").containsEntry("byMember", true);
    }

    @Test
    void teammateAce() {
        List<GameEvent> events = diff(fixture("teammate-ace-before"), fixture("teammate-ace-after"), MEMBER);

        assertThat(types(events)).containsExactly(TEAMMATE_ACE);
        assertThat(live(events, 0).detail()).containsEntry("teammate", "Alex");
        assertThat(live(events, 0).summary()).isEqualTo("Ace de Alex");
    }

    @Test
    void warmupAndDeathmatchAreIgnoredButLiveStartIsAnnounced() {
        assertThat(diff(fixture("warmup-before"), fixture("warmup-after"), MEMBER)).isEmpty();
        assertThat(diff(fixture("deathmatch-before"), fixture("deathmatch-after"), MEMBER)).isEmpty();

        List<GameEvent> started = diff(fixture("warmup-after"), fixture("live-start-after"), MEMBER);
        assertThat(types(started)).containsExactly(MATCH_STARTED);
        assertThat(live(started, 0).detail()).containsEntry("map", "de_mirage").containsEntry("mode", "competitive");
        assertThat(live(started, 0).summary()).isEqualTo("Partie lancée sur de_mirage (compétitif)");
    }

    @Test
    void newMatchOnSameMapIsAReference() {
        assertThat(differ.isNewMatch(fixture("new-match-before"), fixture("new-match-after"))).isTrue();
        assertThat(diff(fixture("new-match-before"), fixture("new-match-after"), MEMBER)).isEmpty();
        assertThat(differ.isNewMatch(fixture("kills-after"), fixture("teamkill-after"))).isFalse();
    }

    @Test
    void gameoverEmitsOneMatchEnded() {
        JsonNode after = fixture("gameover-after");
        Instant startedAt = NOW.minusSeconds(1800);
        List<GameEvent> events = diff(fixture("gameover-before"), after, MEMBER, startedAt);

        assertThat(events).filteredOn(MatchEnded.class::isInstance).hasSize(1);
        MatchEnded ended = (MatchEnded) events.getLast();
        assertThat(ended.provider()).isEqualTo(ProviderKey.GSI);
        Match match = ended.match();
        assertThat(match.result()).isEqualTo("win");
        assertThat(match.id()).isEqualTo("de_mirage:" + startedAt);
        assertThat(match.startedAt()).isEqualTo(startedAt);
        assertThat(match.endedAt()).isEqualTo(NOW);
        assertThat(match.durationSeconds()).isEqualTo(1800);
        assertThat(match.summary()).isEqualTo("Partie gagnée 13-9 sur de_mirage");
        assertThat(match.detail()).containsEntry("score", "13-9").containsEntry("kills", 21)
                .containsEntry("deaths", 14).containsEntry("assists", 5).containsEntry("mvps", 4)
                .containsEntry("map", "de_mirage").containsEntry("mode", "competitive");
        assertThat(types(events.subList(0, events.size() - 1))).containsExactly(ROUND_WON);
        assertThat(live(events, 0).detail()).containsEntry("reason", "time");

        assertThat(diff(after, after, MEMBER)).isEmpty();
    }

    @Test
    void unknownStartStillEndsTheMatch() {
        List<GameEvent> events = diff(fixture("gameover-before"), fixture("gameover-after"), MEMBER);

        Match match = ((MatchEnded) events.getLast()).match();
        assertThat(match.startedAt()).isNull();
        assertThat(match.durationSeconds()).isNull();
        assertThat(match.id()).isEqualTo("de_mirage:" + NOW);
    }

    @Test
    void missingSectionsNeverThrow() {
        JsonNode empty = MAPPER.createObjectNode();
        assertThat(diff(empty, empty, MEMBER)).isEmpty();
        assertThat(diff(fixture("kills-before"), empty, MEMBER)).isEmpty();
        ObjectNode noStats = (ObjectNode) fixture("kills-after");
        ((ObjectNode) noStats.get("player")).remove("match_stats");
        ((ObjectNode) noStats.get("player")).remove("weapons");
        assertThat(diff(fixture("kills-before"), noStats, MEMBER)).isEmpty();
    }

    @Test
    void roundLostWhileDeadIsStillAnnounced() {
        JsonNode own = fixture("round-before");
        List<GameEvent> events = differ.diff(own, own, fixture("round-lost-spectating-after"), MEMBER, null);

        assertThat(types(events)).containsExactly(ROUND_LOST);
        assertThat(live(events, 0).detail()).containsEntry("score", "6-6").containsEntry("reason", "elimination")
                .containsEntry("round", 12);
    }

    @Test
    void gameoverSeenWhileSpectatingEndsTheMatch() {
        JsonNode own = fixture("gameover-before");
        JsonNode spectating = fixture("gameover-spectating-after");
        List<GameEvent> events = differ.diff(own, own, spectating, MEMBER, null);

        assertThat(types(events)).containsExactly(ROUND_WON, MATCH_ENDED);
        Match match = ((MatchEnded) events.getLast()).match();
        assertThat(match.result()).isEqualTo("win");
        // the member's own counters, not the spectated teammate's
        assertThat(match.detail()).containsEntry("score", "13-9").containsEntry("kills", 21)
                .containsEntry("deaths", 14).containsEntry("mvps", 4);
        assertThat(differ.diff(own, spectating, spectating, MEMBER, null)).isEmpty();
    }

    @Test
    void roundSkippedBetweenPayloadsUsesScoreFallback() {
        JsonNode before = fixture("round-before");
        JsonNode after = fixture("round-skipped-after");
        List<GameEvent> events = diff(before, after, MEMBER);

        assertThat(types(events)).containsExactly(ROUND_LOST);
        assertThat(live(events, 0).detail()).containsEntry("score", "6-6").containsEntry("reason", "bomb_exploded")
                .containsEntry("round", 12);
        // a round seen over is never told again when the next one starts
        assertThat(diff(fixture("round-lost-after"), after, MEMBER)).isEmpty();
        assertThat(diff(after, after, MEMBER)).isEmpty();
    }

    @Test
    void foreignProviderIsIgnoredEntirely() {
        assertThat(diff(fixture("kills-before"), fixture("foreign-provider-after"), MEMBER)).isEmpty();
        assertThat(diff(fixture("foreign-provider-after"), fixture("kills-after"), MEMBER)).isEmpty();
    }

    @Test
    void spectatedPayloadNeverEmitsPlayerEvents() {
        JsonNode own = fixture("kills-before");
        JsonNode spectated = fixture("spectated-after");
        assertThat(differ.diff(own, own, spectated, MEMBER, null)).isEmpty();
        // back to the member: only what the member did since their last own payload
        assertThat(types(differ.diff(own, spectated, fixture("kills-after"), MEMBER, null)))
                .containsExactly(KILL_SCORED, KILL_SCORED, MULTIKILL_SCORED);
    }

    @Test
    void cancelledDefuseDoesNotReplant() {
        JsonNode carried = fixture("bomb-carried");
        JsonNode planted = fixture("bomb-planted");
        JsonNode defusing = fixture("bomb-defusing");

        List<GameEvent> events = new java.util.ArrayList<>(diff(carried, planted, MEMBER));
        events.addAll(diff(planted, defusing, MEMBER));
        events.addAll(diff(defusing, planted, MEMBER));

        assertThat(types(events)).containsExactly(BOMB_PLANTED);
        // the planter is known from the bomb section of the payload before
        assertThat(live(events, 0).detail()).containsEntry("byMember", true).containsEntry("side", "own");
    }

    @Test
    void bombDefusedByTheEnemy() {
        List<GameEvent> events = diff(fixture("bomb-planted"), fixture("bomb-defused-after"), MEMBER);

        assertThat(types(events)).containsExactly(BOMB_DEFUSED, ROUND_LOST);
        assertThat(live(events, 0).detail()).containsEntry("byMember", false).containsEntry("by", "Ennemi1")
                .containsEntry("side", "enemy");
        assertThat(live(events, 0).summary()).isEqualTo("Ennemi1 a désamorcé la bombe");
        assertThat(live(events, 1).detail()).containsEntry("score", "5-7").containsEntry("reason", "bomb_defused");
    }

    @Test
    void enemyBombExplodes() {
        List<GameEvent> events = diff(fixture("bomb-enemy-planted"), fixture("bomb-exploded-after"), MEMBER);

        assertThat(types(events)).containsExactly(BOMB_EXPLODED, ROUND_LOST);
        assertThat(live(events, 0).detail()).containsEntry("byMember", false).containsEntry("by", null)
                .containsEntry("side", "enemy");
        assertThat(live(events, 0).summary()).isEqualTo("La bombe adverse a explosé");
        assertThat(live(events, 1).detail()).containsEntry("reason", "bomb_exploded");
        assertThat(live(events, 1).summary()).isEqualTo("Manche perdue 6-6 (bombe explosée)");
    }

    @Test
    void diedAndAssisted() {
        List<GameEvent> events = diff(fixture("died-before"), fixture("died-after"), MEMBER);

        assertThat(types(events)).containsExactly(PLAYER_DIED, ASSIST_MADE);
        assertThat(live(events, 0).detail()).containsEntry("score", "2-3").containsEntry("round", 6);
        assertThat(live(events, 1).summary()).isEqualTo("Assistance");
    }

    @Test
    void fourKillsThenAce() {
        List<GameEvent> events = diff(fixture("ace-before"), fixture("ace-after"), MEMBER);

        assertThat(types(events)).containsExactly(KILL_SCORED, KILL_SCORED, MULTIKILL_SCORED, MULTIKILL_SCORED);
        assertThat(live(events, 2).detail()).containsEntry("kills", 4).containsEntry("label", "4K");
        assertThat(live(events, 3).detail()).containsEntry("kills", 5).containsEntry("label", "ace");
        assertThat(live(events, 3).summary()).isEqualTo("Ace dans la manche");
        assertThat(List.of(live(events, 0).detail().get("headshot"), live(events, 1).detail().get("headshot")))
                .containsOnly(false);
    }

    /** Two payloads of the member's own player: the previous one is both the last own and the last of any player. */
    @Test
    void absurdCounterJumpEmitsNothing() {
        ObjectNode before = (ObjectNode) fixture("reference");
        ((ObjectNode) before.path("player").path("match_stats")).put("kills", 0).put("assists", 0);
        ObjectNode after = (ObjectNode) fixture("reference");
        ((ObjectNode) after.path("player").path("match_stats")).put("kills", 2_000_000_000)
                .put("assists", Integer.MAX_VALUE).put("deaths", 2_000_000_000).put("mvps", 2_000_000_000);

        assertThat(diff(before, after, MEMBER)).isEmpty();
    }

    @Test
    void eventsPerDiffAreCapped() {
        // a forged payload listing 40 teammates with an ace each
        ObjectNode after = (ObjectNode) fixture("reference");
        ObjectNode players = after.putObject("allplayers");
        for (int i = 0; i < 40; i++) {
            ObjectNode mate = players.putObject("7656119800000" + (1000 + i));
            mate.put("name", "Mate " + i).put("team", "T").putObject("state").put("round_kills", 5).put("health", 100);
        }

        assertThat(diff(fixture("reference"), after, MEMBER)).hasSize(30);
    }

    private List<GameEvent> diff(JsonNode before, JsonNode after, String member) {
        return differ.diff(before, before, after, member, null);
    }

    private List<GameEvent> diff(JsonNode before, JsonNode after, String member, Instant startedAt) {
        return differ.diff(before, before, after, member, startedAt);
    }

    private static List<OutboundEventType> types(List<GameEvent> events) {
        return events.stream().map(event -> event instanceof LiveEvent live ? live.type() : MATCH_ENDED).toList();
    }

    private static LiveEvent live(List<GameEvent> events, int index) {
        return (LiveEvent) events.get(index);
    }

    private static JsonNode fixture(String name) {
        try (InputStream in = Cs2DifferTest.class.getResourceAsStream("/gsi/cs2/" + name + ".json")) {
            return MAPPER.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
