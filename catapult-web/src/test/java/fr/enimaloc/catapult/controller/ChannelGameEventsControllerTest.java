package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.ApiService;
import fr.enimaloc.catapult.service.CustomBindingSave;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ChannelGameEventsControllerTest {

    private final ApiService api = mock(ApiService.class);
    private final ChannelGameEventsController controller = new ChannelGameEventsController(api);
    private final UUID binding = UUID.randomUUID();
    private final UUID rule = UUID.randomUUID();

    @Test
    void relaysTheState() {
        GameEventRulesStateDto state = new GameEventRulesStateDto(List.of(), List.of(), 10);
        when(api.gameEventRules("me", binding)).thenReturn(new CustomBindingSave<>(200, state, null));

        ResponseEntity<?> answer = controller.state("me", binding);

        assertThat(answer.getStatusCode().value()).isEqualTo(200);
        assertThat(answer.getBody()).isSameAs(state);
    }

    @Test
    void relaysARefusalWithItsCode() {
        when(api.gameEventRules("me", binding)).thenReturn(new CustomBindingSave<>(404, null, ErrorCode.NOT_FOUND));
        when(api.addGameEventRule("me", binding, new GameEventRuleRequest("faceit", "elo", null, null)))
                .thenReturn(new CustomBindingSave<>(409, null, ErrorCode.LIMIT_REACHED));

        assertThat(controller.state("me", binding).getStatusCode().value()).isEqualTo(404);
        ResponseEntity<?> refused = controller.add("me", binding, new GameEventRuleRequest("faceit", "elo", null, null));
        assertThat(refused.getStatusCode().value()).isEqualTo(409);
        assertThat(((org.springframework.http.ProblemDetail) refused.getBody()).getProperties())
                .containsEntry(ErrorCode.PROPERTY, "limit_reached");
    }

    @Test
    void addsAndDeletes() {
        GameEventRuleDto dto = new GameEventRuleDto(rule, "faceit", "elo", "Elo", null, null);
        when(api.addGameEventRule("me", binding, new GameEventRuleRequest("faceit", "elo", null, null)))
                .thenReturn(new CustomBindingSave<>(201, dto, null));
        when(api.deleteGameEventRule("me", binding, rule)).thenReturn(204);

        assertThat(controller.add("me", binding, new GameEventRuleRequest("faceit", "elo", null, null)).getBody())
                .isSameAs(dto);
        assertThat(controller.delete("me", binding, rule).getStatusCode().value()).isEqualTo(204);
    }

    @Test
    void unreachableIs502() {
        when(api.gameEventRules("me", binding)).thenReturn(new CustomBindingSave<>(0, null, null));
        assertThat(controller.state("me", binding).getStatusCode().value()).isEqualTo(502);
    }

    @Test
    void aRefusalWithoutCodeHasNoBody() {
        when(api.gameEventRules("me", binding)).thenReturn(new CustomBindingSave<>(403, null, null));

        ResponseEntity<?> answer = controller.state("me", binding);

        assertThat(answer.getStatusCode().value()).isEqualTo(403);
        assertThat(answer.getBody()).isNull();
    }

    @Test
    void relaysACardsRoutes() {
        EventRoutesStateDto state = new EventRoutesStateDto(List.of(), List.of());
        EventRouteRequest tick = new EventRouteRequest(null, "MATCH_ENDED", null, "TWITCHAT", null, true);
        EventLineResetRequest reset = new EventLineResetRequest(null, "MATCH_ENDED");
        when(api.gameEventRoutes("me", binding)).thenReturn(new CustomBindingSave<>(200, state, null));
        when(api.setGameEventRoute("me", binding, tick)).thenReturn(new CustomBindingSave<>(200, state, null));
        when(api.resetGameEventRoute("me", binding, reset))
                .thenReturn(new CustomBindingSave<>(400, null, ErrorCode.INVALID));

        assertThat(controller.routes("me", binding).getBody()).isSameAs(state);
        assertThat(controller.setRoute("me", binding, tick).getBody()).isSameAs(state);
        ResponseEntity<?> refused = controller.resetRoute("me", binding, reset);
        assertThat(refused.getStatusCode().value()).isEqualTo(400);
        assertThat(((org.springframework.http.ProblemDetail) refused.getBody()).getProperties())
                .containsEntry(ErrorCode.PROPERTY, "invalid");
    }

    @Test
    void relaysTheDefaultRoutes() {
        EventRoutesStateDto state = new EventRoutesStateDto(List.of(), List.of());
        EventRouteRequest tick = new EventRouteRequest("ALL_GAMES", "ACHIEVEMENTS", null, "TWITCHAT", null, true);
        EventLineResetRequest reset = new EventLineResetRequest("INCOMPLETE", "ACHIEVEMENTS");
        when(api.defaultEventRoutes("me")).thenReturn(new CustomBindingSave<>(200, state, null));
        when(api.setDefaultEventRoute("me", tick)).thenReturn(new CustomBindingSave<>(200, state, null));
        when(api.resetDefaultEventRoute("me", reset)).thenReturn(new CustomBindingSave<>(200, state, null));

        assertThat(controller.defaultRoutes("me").getBody()).isSameAs(state);
        assertThat(controller.setDefaultRoute("me", tick).getBody()).isSameAs(state);
        assertThat(controller.resetDefaultRoute("me", reset).getBody()).isSameAs(state);
        when(api.defaultEventRoutes("me")).thenReturn(new CustomBindingSave<>(0, null, null));
        assertThat(controller.defaultRoutes("me").getStatusCode().value()).isEqualTo(502);
    }
}
