package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.DestinationRef;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.EventLineDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookUsageDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class MockGameEventsTest {

    private final MockGameEvents events = new MockGameEvents();
    private final UUID binding = UUID.randomUUID();

    @Test
    void addsListsAndDeletesRules() {
        var added = events.add(binding, new GameEventRuleRequest("faceit", "elo", new BigDecimal("2000"), "UP"));

        assertThat(added.status()).isEqualTo(201);
        assertThat(added.body().statName()).isEqualTo("Elo");
        assertThat(events.state(binding).body().rules()).hasSize(1);
        assertThat(events.state(binding).body().options()).isNotEmpty();
        assertThat(events.delete(binding, added.body().id())).isEqualTo(204);
        assertThat(events.state(binding).body().rules()).isEmpty();
        assertThat(events.delete(binding, UUID.randomUUID())).isEqualTo(404);
    }

    @Test
    void refusesAnUnknownStatAHalfThresholdAndAnEleventhRule() {
        assertThat(events.add(binding, new GameEventRuleRequest("faceit", "nope", null, null)).code())
                .isEqualTo(ErrorCode.INVALID);
        assertThat(events.add(binding, new GameEventRuleRequest("faceit", "elo", BigDecimal.ONE, null)).code())
                .isEqualTo(ErrorCode.INVALID);
        assertThat(events.add(binding, new GameEventRuleRequest("riot", "solo", BigDecimal.ONE, "UP")).code())
                .isEqualTo(ErrorCode.INVALID);
        for (int i = 0; i < 10; i++) {
            events.add(binding, new GameEventRuleRequest("faceit", "elo", BigDecimal.valueOf(i), "UP"));
        }
        assertThat(events.add(binding, new GameEventRuleRequest("faceit", "elo", null, null)).code())
                .isEqualTo(ErrorCode.LIMIT_REACHED);
    }

    private static final UUID HOOK = UUID.randomUUID();
    private static final MockGameEvents.Destinations DESTINATIONS = new MockGameEvents.Destinations(
            List.of(new WebhookDto(HOOK, "Discord", "discord.com", "DISCORD", List.of("*"), null, true, null, 0, null,
                    null)), true, "MATCH_ENDED"::equals);

    private static EventRouteRequest tick(String scope, String kind, UUID ruleId, String destination, UUID webhookId,
                                          boolean on) {
        return new EventRouteRequest(scope, kind, ruleId, destination, webhookId, on);
    }

    private static EventLineDto line(EventRoutesStateDto state, String scope, String kind) {
        return state.lines().stream().filter(line -> line.scope().equals(scope) && line.kind().equals(kind))
                .findFirst().orElseThrow();
    }

    @Test
    void aCardLineFollowsTheDefaultUntilTicked_thenCopiesItFirst() {
        events.setDefault(tick("ALL_GAMES", "MATCH_ENDED", null, "WEBHOOK", HOOK, true), DESTINATIONS);

        EventRoutesStateDto before = events.routes(binding, "LoL", DESTINATIONS).body();
        assertThat(before.destinations()).extracting(EventRoutesStateDto.DestinationDto::kind)
                .containsExactly("TWITCHAT", "WEBHOOK");
        assertThat(line(before, "BINDING", "MATCH_ENDED").customized()).isFalse();
        assertThat(line(before, "BINDING", "MATCH_ENDED").followsDefault())
                .containsExactly(new DestinationRef("WEBHOOK", HOOK));
        assertThat(line(before, "BINDING", "MATCH_ENDED").twitchatActionEnabled()).isTrue();
        assertThat(line(before, "BINDING", "ACHIEVEMENTS").twitchatActionEnabled()).isFalse();

        EventRoutesStateDto after = events.setRoute(binding, "LoL",
                tick(null, "MATCH_ENDED", null, "TWITCHAT", null, true), DESTINATIONS).body();
        assertThat(line(after, "BINDING", "MATCH_ENDED").customized()).isTrue();
        assertThat(line(after, "BINDING", "MATCH_ENDED").routes())
                .containsExactlyInAnyOrder(new DestinationRef("WEBHOOK", HOOK), new DestinationRef("TWITCHAT", null));

        EventRoutesStateDto reset = events.resetRoute(binding, new EventLineResetRequest(null, "MATCH_ENDED"),
                DESTINATIONS).body();
        assertThat(line(reset, "BINDING", "MATCH_ENDED").customized()).isFalse();
    }

    @Test
    void theIncompleteBlockFollowsAllGames_andTheDefaultsHaveNoRule() {
        events.setDefault(tick("ALL_GAMES", "ACHIEVEMENTS", null, "TWITCHAT", null, true), DESTINATIONS);

        EventRoutesStateDto defaults = events.defaults(DESTINATIONS).body();

        assertThat(defaults.lines()).hasSize(50).noneMatch(line -> line.kind().equals("RULE"));
        assertThat(line(defaults, "INCOMPLETE", "ACHIEVEMENTS").followsDefault())
                .containsExactly(new DestinationRef("TWITCHAT", null));
        assertThat(events.setDefault(tick("BINDING", "ACHIEVEMENTS", null, "TWITCHAT", null, true), DESTINATIONS)
                .code()).isEqualTo(ErrorCode.INVALID);
        assertThat(events.setDefault(tick("ALL_GAMES", "RULE", UUID.randomUUID(), "TWITCHAT", null, true),
                DESTINATIONS).code()).isEqualTo(ErrorCode.INVALID);
    }

    @Test
    void aRuleHasItsOwnLine_goneWithIt() {
        var rule = events.add(binding, new GameEventRuleRequest("faceit", "elo", new BigDecimal("2000.00"), "UP"))
                .body();

        EventRoutesStateDto state = events.setRoute(binding, "LoL",
                tick("BINDING", "RULE", rule.id(), "WEBHOOK", HOOK, true), DESTINATIONS).body();

        EventLineDto line = line(state, "BINDING", "RULE");
        assertThat(line.label()).isEqualTo("Elo >= 2000");
        assertThat(line.routes()).containsExactly(new DestinationRef("WEBHOOK", HOOK));
        assertThat(events.usagesOf(HOOK)).singleElement()
                .isEqualTo(new WebhookUsageDto("BINDING", binding, "LoL", "RULE", "Elo >= 2000"));
        events.delete(binding, rule.id());
        assertThat(events.usagesOf(HOOK)).isEmpty();
    }

    @Test
    void refusesWhatCatapultApiRefuses() {
        assertThat(events.setRoute(binding, "LoL", tick("ALL_GAMES", "MATCH_ENDED", null, "TWITCHAT", null, true),
                DESTINATIONS).code()).isEqualTo(ErrorCode.INVALID);
        assertThat(events.setRoute(binding, "LoL", tick(null, "MATCH_ENDED", null, "WEBHOOK", UUID.randomUUID(),
                true), DESTINATIONS).code()).isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(events.setRoute(binding, "LoL", tick(null, "RULE", UUID.randomUUID(), "TWITCHAT", null, true),
                DESTINATIONS).code()).isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(events.setRoute(binding, "LoL", new EventRouteRequest(null, "MATCH_ENDED", null, "TWITCHAT", null,
                null), DESTINATIONS).code()).isEqualTo(ErrorCode.INVALID);
        assertThat(events.resetRoute(binding, new EventLineResetRequest(null, "RULE"), DESTINATIONS).code())
                .isEqualTo(ErrorCode.INVALID);
    }

    @Test
    void usagesNameTheCardsAndTheDefaults() {
        events.setRoute(binding, "LoL", tick(null, "MATCH_ENDED", null, "WEBHOOK", HOOK, true), DESTINATIONS);
        events.setDefault(tick("INCOMPLETE", "ACHIEVEMENTS", null, "WEBHOOK", HOOK, true), DESTINATIONS);

        assertThat(events.usagesOf(HOOK)).containsExactly(
                new WebhookUsageDto("BINDING", binding, "LoL", "MATCH_ENDED", null),
                new WebhookUsageDto("INCOMPLETE", null, null, "ACHIEVEMENTS", null));

        events.setRoute(binding, "LoL", tick(null, "MATCH_ENDED", null, "WEBHOOK", HOOK, false), DESTINATIONS);
        events.resetDefault(new EventLineResetRequest("INCOMPLETE", "ACHIEVEMENTS"), DESTINATIONS);
        assertThat(events.usagesOf(HOOK)).isEmpty();
    }

    @Test
    void theDefaultsAndTheGamesWithLiveEventsListTheirLiveLines() {
        EventRoutesStateDto defaults = events.defaults(DESTINATIONS).body();
        assertThat(defaults.lines().stream().filter(line -> "live".equals(line.group())))
                .hasSize(44);
        assertThat(line(defaults, "ALL_GAMES", "KILL_SCORED").group()).isEqualTo("live");
        assertThat(line(defaults, "ALL_GAMES", "MATCH_ENDED").group()).isNull();

        EventRoutesStateDto cs2 = events.routes(binding, "Counter-Strike 2", DESTINATIONS).body();
        assertThat(cs2.lines().stream().filter(line -> "live".equals(line.group()))).hasSize(14);
        EventRoutesStateDto other = events.routes(UUID.randomUUID(), "LoL", DESTINATIONS).body();
        assertThat(other.lines()).noneMatch(line -> "live".equals(line.group()));

        EventRoutesStateDto ticked = events.setRoute(binding, "Counter-Strike 2",
                tick(null, "KILL_SCORED", null, "TWITCHAT", null, true), DESTINATIONS).body();
        assertThat(line(ticked, "BINDING", "KILL_SCORED").customized()).isTrue();
    }

    @Test
    void gsiSetupAnswersLikeTheApi_andADownloadCreatesTheToken() {
        assertThat(events.routes(binding, "Dota 2", DESTINATIONS).body().gsiGame()).isEqualTo("dota2");
        assertThat(events.routes(binding, "Counter-Strike 2", DESTINATIONS).body().gsiGame()).isEqualTo("cs2");
        assertThat(events.routes(binding, "LoL", DESTINATIONS).body().gsiGame()).isNull();

        assertThat(events.gsiSetup().tokenExists()).isFalse();
        assertThat(events.gsiSetup().games().get("cs2").lastReceivedAt()).isNull();
        assertThat(events.gsiConfigFile("cs2")).contains("\"token\" \"cat_mock\"");
        assertThat(events.gsiConfigFile("quake")).isNull();
        assertThat(events.gsiSetup().tokenExists()).isTrue();
        assertThat(events.gsiSetup().games().get("cs2").lastReceivedAt()).isNotNull();

        events.regenerateGsiToken();
        assertThat(events.gsiConfigFile("cs2")).doesNotContain("\"token\" \"cat_mock\"");
    }
}
