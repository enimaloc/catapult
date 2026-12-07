package fr.enimaloc.catapult.simulation.gsi;

import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.gameevents.GameEvent;
import fr.enimaloc.catapult.service.gsi.Cs2Differ;
import fr.enimaloc.catapult.service.gsi.Dota2Differ;
import fr.enimaloc.catapult.service.gsi.GsiDiffer;
import fr.enimaloc.catapult.service.gsi.GsiGame;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static fr.enimaloc.catapult.event.outbound.OutboundEventType.*;
import static org.assertj.core.api.Assertions.assertThat;

class SimulatedGsiMatchTest {

    private static final String MEMBER = "76561198000000001";

    @Test
    void cs2ScriptTellsEveryTypeOfTheGameThenTheMatchEnd() {
        List<GameEvent> events = replay(GsiGame.CS2, new Cs2Differ());

        assertThat(liveTypes(events)).containsAll(Set.of(KILL_SCORED, PLAYER_DIED, ASSIST_MADE, MULTIKILL_SCORED,
                ROUND_WON, ROUND_LOST, MVP_EARNED, BOMB_PLANTED, BOMB_DEFUSED, BOMB_EXPLODED, CLUTCH_WON,
                OPENING_KILL, TEAMMATE_ACE, MATCH_STARTED));
        assertThat(events).anyMatch(GameEvent.MatchEnded.class::isInstance);
    }

    @Test
    void dota2ScriptTellsEveryTypeOfTheGameThenTheMatchEnd() {
        List<GameEvent> events = replay(GsiGame.DOTA2, new Dota2Differ());

        assertThat(liveTypes(events)).containsAll(Set.of(KILL_SCORED, PLAYER_DIED, ASSIST_MADE, MULTIKILL_SCORED,
                KILLSTREAK_REACHED, MATCH_STARTED, HERO_LEVEL_UP, ITEM_PURCHASED, ROSHAN_KILLED, AEGIS_PICKED_UP,
                TIP_RECEIVED, BUILDING_LOST, BUYBACK_USED));
        assertThat(events).anyMatch(GameEvent.MatchEnded.class::isInstance);
    }

    @Test
    void everyPayloadComesFromTheMemberAndTheRightGame() {
        for (GsiGame game : GsiGame.values()) {
            List<JsonNode> script = SimulatedGsiMatch.script(game, MEMBER);
            assertThat(script).isNotEmpty();
            assertThat(script).allSatisfy(payload -> {
                assertThat(payload.path("provider").path("appid").asInt()).isEqualTo(Integer.parseInt(game.appId()));
                assertThat(payload.path("provider").path("steamid").asString()).isEqualTo(MEMBER);
                assertThat(payload.path("player").path("steamid").asString()).isEqualTo(MEMBER);
            });
        }
    }

    /** What ingest does: the differ is fed the member's last own payload and their last payload of any kind. */
    private static List<GameEvent> replay(GsiGame game, GsiDiffer differ) {
        List<GameEvent> events = new ArrayList<>();
        JsonNode own = null;
        JsonNode any = null;
        Instant startedAt = null;
        for (JsonNode payload : SimulatedGsiMatch.script(game, MEMBER)) {
            List<GameEvent> told = differ.diff(own, any, payload, MEMBER, startedAt);
            events.addAll(told);
            if (told.stream().anyMatch(e -> e instanceof GameEvent.LiveEvent live && live.type() == MATCH_STARTED)) {
                startedAt = Instant.now();
            }
            any = payload;
            if (differ.isOwnPlayer(payload, MEMBER)) {
                own = payload;
            }
        }
        return events;
    }

    private static Set<OutboundEventType> liveTypes(List<GameEvent> events) {
        Set<OutboundEventType> types = EnumSet.noneOf(OutboundEventType.class);
        events.stream().filter(GameEvent.LiveEvent.class::isInstance)
                .forEach(e -> types.add(((GameEvent.LiveEvent) e).type()));
        return types;
    }
}
