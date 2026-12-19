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

class Dota2DifferTest {

    private static final String MEMBER = "76561198000000001";
    private static final Instant NOW = Instant.parse("2026-12-07T20:00:00Z");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final Dota2Differ differ = new Dota2Differ(Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void firstStateIsAReference() {
        assertThat(diff(null, fixture("reference"))).isEmpty();
        assertThat(differ.diff(fixture("reference"), null, fixture("kills-after"), MEMBER, null)).isEmpty();
    }

    @Test
    void killsWithStreak() {
        List<GameEvent> events = diff(fixture("reference"), fixture("kills-after"));

        assertThat(types(events)).containsExactly(KILL_SCORED, KILLSTREAK_REACHED, ASSIST_MADE);
        LiveEvent kill = live(events, 0);
        assertThat(kill.provider()).isEqualTo(ProviderKey.GSI);
        assertThat(kill.summary()).isEqualTo("Kill (série de 3)");
        assertThat(kill.detail()).containsEntry("streak", 3);
        LiveEvent streak = live(events, 1);
        assertThat(streak.summary()).isEqualTo("Killing Spree (série de 3)");
        assertThat(streak.detail()).containsEntry("streak", 3).containsEntry("label", "Killing Spree");
        assertThat(live(events, 2).summary()).isEqualTo("Assistance");
    }

    @Test
    void streakThresholdsFireOnce() {
        List<GameEvent> events = diff(fixture("reference"), fixture("streak-after"));

        assertThat(types(events)).containsExactly(KILL_SCORED, KILL_SCORED, KILL_SCORED, MULTIKILL_SCORED,
                KILLSTREAK_REACHED, KILLSTREAK_REACHED, KILLSTREAK_REACHED);
        assertThat(events.subList(0, 3).stream().map(event -> ((LiveEvent) event).summary()))
                .containsExactly("Kill (série de 3)", "Kill (série de 4)", "Kill (série de 5)");
        assertThat(live(events, 3).summary()).isEqualTo("Triple kill");
        assertThat(live(events, 3).detail()).containsEntry("kills", 3).containsEntry("label", "Triple kill");
        assertThat(events.subList(4, 7).stream().map(event -> ((LiveEvent) event).detail().get("label")))
                .containsExactly("Killing Spree", "Dominating", "Mega Kill");

        // the same streak seen again tells nothing
        assertThat(diff(fixture("streak-after"), fixture("streak-after"))).isEmpty();
    }

    @Test
    void rampageAndBeyondGodlikeOnce() {
        List<GameEvent> rampage = diff(fixture("reference"), fixture("rampage-after"));
        assertThat(types(rampage)).filteredOn(type -> type == MULTIKILL_SCORED).hasSize(1);
        LiveEvent multikill = (LiveEvent) rampage.stream()
                .filter(event -> ((LiveEvent) event).type() == MULTIKILL_SCORED).findFirst().orElseThrow();
        assertThat(multikill.summary()).isEqualTo("Rampage !");
        assertThat(multikill.detail()).containsEntry("kills", 5).containsEntry("label", "Rampage");

        ObjectNode nine = (ObjectNode) fixture("reference");
        ((ObjectNode) nine.path("player")).put("kill_streak", 9).put("kills", 20);
        ObjectNode ten = nine.deepCopy();
        ((ObjectNode) ten.path("player")).put("kill_streak", 10).put("kills", 21);
        ObjectNode eleven = ten.deepCopy();
        ((ObjectNode) eleven.path("player")).put("kill_streak", 11).put("kills", 22);
        List<GameEvent> godlike = diff(nine, ten);
        assertThat(types(godlike)).containsExactly(KILL_SCORED, KILLSTREAK_REACHED);
        assertThat(live(godlike, 1).summary()).isEqualTo("Beyond Godlike (série de 10)");
        assertThat(types(diff(ten, eleven))).containsExactly(KILL_SCORED);
    }

    @Test
    void deathResetsTheStreak() {
        List<GameEvent> events = diff(fixture("reference"), fixture("died-after"));

        assertThat(types(events)).containsExactly(PLAYER_DIED);
        assertThat(live(events, 0).summary()).isEqualTo("Mort");
        // a new streak after a death reaches its thresholds again
        assertThat(types(diff(fixture("died-after"), fixture("kills-after"))))
                .contains(KILLSTREAK_REACHED);
    }

    @Test
    void consumableIsNotAnItemPurchase() {
        assertThat(diff(fixture("reference"), fixture("consumables-after"))).isEmpty();
    }

    @Test
    void newItemIsAPurchase() {
        List<GameEvent> events = diff(fixture("reference"), fixture("bkb-after"));

        // the boots only moved: only the assembled item is told
        assertThat(types(events)).containsExactly(ITEM_PURCHASED);
        assertThat(live(events, 0).summary()).isEqualTo("Objet acheté : Black King Bar");
        assertThat(live(events, 0).detail()).containsEntry("item", "Black King Bar");
    }

    @Test
    void roshanAegisTip() {
        List<GameEvent> events = diff(fixture("reference"), fixture("events-after"));

        assertThat(types(events)).containsExactly(ROSHAN_KILLED, AEGIS_PICKED_UP, TIP_RECEIVED);
        assertThat(live(events, 0).summary()).isEqualTo("Roshan tué par Radiant");
        assertThat(live(events, 0).detail()).containsEntry("team", "radiant");
        assertThat(live(events, 1).summary()).isEqualTo("Aegis récupéré");
        // a player's own payload does not name the sender: never a bare player id
        assertThat(live(events, 2).summary()).isEqualTo("Pourboire reçu");
        assertThat(live(events, 2).detail()).doesNotContainKey("from").containsEntry("amount", 50);

        // events already seen are not told again
        assertThat(diff(fixture("events-after"), fixture("events-after"))).isEmpty();
    }

    @Test
    void roshanStateTellsWhenNoEventsSection() {
        ObjectNode before = (ObjectNode) fixture("reference");
        ObjectNode after = (ObjectNode) fixture("events-after");
        before.remove("events");
        after.remove("events");

        List<GameEvent> events = diff(before, after);

        assertThat(types(events)).containsExactly(ROSHAN_KILLED);
        assertThat(live(events, 0).summary()).isEqualTo("Roshan tué");
    }

    @Test
    void buildingLostIgnoresAncient() {
        List<GameEvent> events = diff(fixture("reference"), fixture("buildings-after"));

        assertThat(types(events)).containsExactly(BUILDING_LOST, BUILDING_LOST);
        assertThat(events.stream().map(event -> ((LiveEvent) event).detail().get("building")))
                .containsExactlyInAnyOrder("Tour T1 (haut)", "Caserne de mêlée (bas)");
        assertThat(events.stream().map(event -> ((LiveEvent) event).summary()))
                .contains("Bâtiment perdu : Tour T1 (haut)");
    }

    @Test
    void buybackWhileDead() {
        List<GameEvent> events = diff(fixture("buyback-before"), fixture("buyback-after"));

        assertThat(types(events)).containsExactly(BUYBACK_USED);
        assertThat(live(events, 0).summary()).isEqualTo("Buyback");
        // the cooldown starting while alive is not a buyback
        assertThat(diff(fixture("reference"), fixture("buyback-after"))).isEmpty();
    }

    @Test
    void levelUpFlagsUltimate() {
        List<GameEvent> events = diff(fixture("level-before"), fixture("level-after"));

        assertThat(types(events)).containsExactly(HERO_LEVEL_UP);
        assertThat(live(events, 0).summary()).isEqualTo("Niveau 6 (ultime)");
        assertThat(live(events, 0).detail()).containsEntry("level", 6).containsEntry("ultimate", true);

        ObjectNode seven = (ObjectNode) fixture("level-after");
        ((ObjectNode) seven.path("hero")).put("level", 7);
        List<GameEvent> plain = diff(fixture("level-after"), seven);
        assertThat(live(plain, 0).summary()).isEqualTo("Niveau 7");
        assertThat(live(plain, 0).detail()).containsEntry("ultimate", false);
    }

    @Test
    void preGameKillsIgnored() {
        assertThat(diff(fixture("pre-game"), fixture("pre-game-kills-after"))).isEmpty();
    }

    @Test
    void matchStartedOnGameInProgress() {
        ObjectNode started = (ObjectNode) fixture("pre-game");
        ((ObjectNode) started.path("map")).put("game_state", "DOTA_GAMERULES_STATE_GAME_IN_PROGRESS");

        List<GameEvent> events = diff(fixture("pre-game"), started);

        assertThat(types(events)).containsExactly(MATCH_STARTED);
        assertThat(live(events, 0).summary()).isEqualTo("Partie lancée avec Axe");
        assertThat(live(events, 0).detail()).containsEntry("hero", "Axe");
        assertThat(diff(started, started)).isEmpty();
    }

    @Test
    void newMatchIdIsAReference() {
        assertThat(diff(fixture("reference"), fixture("new-match-after"))).isEmpty();
    }

    @Test
    void foreignPlayerIsIgnored() {
        assertThat(diff(fixture("reference"), fixture("foreign-player-after"))).isEmpty();
        assertThat(differ.isOwnClient(fixture("foreign-player-after"), MEMBER)).isFalse();
        assertThat(differ.isOwnClient(fixture("reference"), MEMBER)).isTrue();
    }

    @Test
    void winTeamEmitsOneMatchEnded() {
        Instant startedAt = NOW.minusSeconds(2400);
        List<GameEvent> events = differ.diff(fixture("reference"), fixture("reference"), fixture("post-game"),
                MEMBER, startedAt);

        assertThat(events).hasSize(1).first().isInstanceOf(MatchEnded.class);
        MatchEnded ended = (MatchEnded) events.getFirst();
        assertThat(ended.provider()).isEqualTo(ProviderKey.GSI);
        Match match = ended.match();
        assertThat(match.id()).isEqualTo("dota2:8012345678");
        assertThat(match.result()).isEqualTo("win");
        assertThat(match.summary()).isEqualTo("Partie gagnée");
        assertThat(match.durationSeconds()).isEqualTo(2145);
        assertThat(match.startedAt()).isEqualTo(startedAt);
        assertThat(match.endedAt()).isEqualTo(NOW);
        assertThat(match.detail()).containsEntry("kills", 4).containsEntry("deaths", 2).containsEntry("assists", 5)
                .containsEntry("hero", "Axe");

        // seen again once over: told once
        assertThat(diff(fixture("post-game"), fixture("post-game"))).isEmpty();

        ObjectNode lost = (ObjectNode) fixture("post-game");
        ((ObjectNode) lost.path("map")).put("win_team", "dire");
        Match loss = ((MatchEnded) diff(fixture("reference"), lost).getFirst()).match();
        assertThat(loss.result()).isEqualTo("loss");
        assertThat(loss.summary()).isEqualTo("Partie perdue");
        assertThat(loss.startedAt()).isEqualTo(NOW.minusSeconds(2145));
    }

    @Test
    void missingSectionsNeverThrow() {
        JsonNode empty = MAPPER.createObjectNode();
        assertThat(diff(empty, empty)).isEmpty();
        assertThat(diff(fixture("reference"), empty)).isEmpty();
        ObjectNode bare = (ObjectNode) fixture("reference");
        bare.remove(List.of("player", "hero", "items", "events", "buildings", "roshan"));
        assertThat(diff(fixture("reference"), bare)).isEmpty();
        assertThat(diff(bare, fixture("reference"))).isEmpty();
    }

    @Test
    void spectatedMatchEmitsNothing() {
        JsonNode before = fixture("spectator-before");
        JsonNode after = fixture("spectator-after");

        assertThat(diff(before, after)).isEmpty();
        assertThat(differ.diff(null, before, after, MEMBER, null)).isEmpty();
    }

    @Test
    void courierRoundTripIsAnnouncedOnce() {
        ObjectNode beforePurchase = (ObjectNode) fixture("reference");
        ((ObjectNode) beforePurchase.path("items")).putObject("stash0").put("name", "empty");
        ((ObjectNode) beforePurchase.path("player")).put("gold", 1700);
        List<JsonNode> steps = List.of(beforePurchase, fixture("reference"), fixture("courier-carrying"),
                fixture("courier-delivered"));

        List<GameEvent> events = new java.util.ArrayList<>();
        for (int i = 1; i < steps.size(); i++) {
            events.addAll(diff(steps.get(i - 1), steps.get(i)));
        }

        assertThat(types(events)).containsExactly(ITEM_PURCHASED);
        assertThat(live(events, 0).detail()).containsEntry("item", "Ogre Axe");
    }

    @Test
    void pickedUpItemWithoutGoldSpentIsNotAPurchase() {
        assertThat(diff(fixture("reference"), fixture("picked-up-after"))).isEmpty();
        ObjectNode noGold = (ObjectNode) fixture("bkb-after");
        ((ObjectNode) noGold.path("player")).remove("gold");
        assertThat(diff(fixture("reference"), noGold)).isEmpty();
    }

    @Test
    void neutralItemIsNotAPurchase() {
        assertThat(diff(fixture("reference"), fixture("neutral-after"))).isEmpty();
    }

    @Test
    void preGamePurchaseAndLevelCount() {
        ObjectNode after = (ObjectNode) fixture("pre-game");
        ((ObjectNode) after.path("hero")).put("level", 2);
        ((ObjectNode) after.path("items")).putObject("slot4").put("name", "item_magic_wand");
        ((ObjectNode) after.path("player")).put("gold", 400);

        List<GameEvent> events = diff(fixture("pre-game"), after);

        assertThat(types(events)).containsExactly(HERO_LEVEL_UP, ITEM_PURCHASED);
        assertThat(live(events, 1).summary()).isEqualTo("Objet acheté : Magic Wand");
    }

    @Test
    void multikillNeedsKillsCloseInTime() {
        ObjectNode late = (ObjectNode) fixture("streak-after");
        ((ObjectNode) late.path("map")).put("clock_time", 834);

        assertThat(types(diff(fixture("reference"), late))).doesNotContain(MULTIKILL_SCORED)
                .contains(KILL_SCORED, KILLSTREAK_REACHED);
    }

    @Test
    void streakResetByDeathInSamePayload() {
        ObjectNode before = (ObjectNode) fixture("reference");
        ((ObjectNode) before.path("player")).put("kill_streak", 4);
        ObjectNode after = (ObjectNode) fixture("reference");
        ((ObjectNode) after.path("player")).put("kills", 7).put("deaths", 3).put("kill_streak", 3);
        ((ObjectNode) after.path("map")).put("clock_time", 860);

        List<GameEvent> events = diff(before, after);

        // the new streak after the death reaches its thresholds again; no kill ranked above it
        assertThat(types(events)).containsExactly(KILL_SCORED, KILL_SCORED, KILL_SCORED, KILLSTREAK_REACHED,
                PLAYER_DIED);
        assertThat(events.subList(0, 3).stream().map(event -> ((LiveEvent) event).summary()))
                .containsExactly("Kill", "Kill (série de 2)", "Kill (série de 3)");
    }

    @Test
    void absurdCounterJumpEmitsNothing() {
        ObjectNode before = (ObjectNode) fixture("reference");
        ((ObjectNode) before.path("player")).put("kills", 0).put("assists", 0).put("deaths", 0);
        ObjectNode after = (ObjectNode) fixture("reference");
        ((ObjectNode) after.path("player")).put("kills", 2_000_000_000).put("assists", Integer.MAX_VALUE)
                .put("deaths", 2_000_000_000).put("kill_streak", 0);

        assertThat(diff(before, after)).isEmpty();
    }

    @Test
    void levelOutOfRangeEmitsNothing() {
        ObjectNode huge = (ObjectNode) fixture("reference");
        ((ObjectNode) huge.path("hero")).put("level", 2_000_000_000);
        ObjectNode over = (ObjectNode) fixture("reference");
        ((ObjectNode) over.path("hero")).put("level", 31);

        assertThat(diff(fixture("reference"), huge)).isEmpty();
        assertThat(diff(fixture("reference"), over)).isEmpty();
        assertThat(diff(huge, fixture("reference"))).isEmpty();
    }

    @Test
    void eventsPerDiffAreCapped() {
        ObjectNode after = (ObjectNode) fixture("reference");
        ((ObjectNode) after.path("player")).put("kills", 14).put("kill_streak", 12).put("deaths", 12)
                .put("assists", 15);
        ((ObjectNode) after.path("map")).put("clock_time", 823);

        assertThat(diff(fixture("reference"), after)).hasSize(30);
    }

    private List<GameEvent> diff(JsonNode before, JsonNode after) {
        return differ.diff(before, before, after, MEMBER, null);
    }

    private static List<OutboundEventType> types(List<GameEvent> events) {
        return events.stream().map(event -> event instanceof LiveEvent live ? live.type() : MATCH_ENDED).toList();
    }

    private static LiveEvent live(List<GameEvent> events, int index) {
        return (LiveEvent) events.get(index);
    }

    private static JsonNode fixture(String name) {
        try (InputStream in = Dota2DifferTest.class.getResourceAsStream("/gsi/dota2/" + name + ".json")) {
            return MAPPER.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
