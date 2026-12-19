package fr.enimaloc.catapult.common.dto.gameevents;

import java.util.List;
import java.util.UUID;

/**
 * Where the game events of one card, or of the member's defaults, go: the destinations the member can tick (one
 * column each) and the lines (one kind of event each). {@code gsiGame}: the slug (cs2, dota2) of a card whose game
 * reports live through the Game State Integration, null for the others and for the defaults.
 */
public record EventRoutesStateDto(List<DestinationDto> destinations, List<EventLineDto> lines, String gsiGame) {

    public EventRoutesStateDto(List<DestinationDto> destinations, List<EventLineDto> lines) {
        this(destinations, lines, null);
    }

    /**
     * A destination: {@code kind} TWITCHAT (no {@code webhookId}, {@code enabled} when the widget is on) or WEBHOOK
     * (one of the member's webhooks, by its name, {@code enabled} false when it is turned off).
     */
    public record DestinationDto(String kind, UUID webhookId, String name, boolean enabled) {
    }

    /** One destination ticked on a line: {@code kind} TWITCHAT or WEBHOOK with its {@code webhookId}. */
    public record DestinationRef(String kind, UUID webhookId) {
    }

    /**
     * One line. {@code scope}: BINDING (a card), ALL_GAMES or INCOMPLETE (the defaults). {@code kind}: MATCH_ENDED,
     * ACHIEVEMENTS, NOTABLE_STATS, a live kind (KILL_SCORED...), or RULE with its {@code ruleId} and {@code label} (null for the others).
     * {@code available}: whether a source covering the game can produce it (always true on the defaults and for a
     * rule). {@code customized}: whether the line has its own choice, then {@code routes} are its destinations
     * (none means nothing is sent); when not, it goes to {@code followsDefault}, what it inherits (the parent card,
     * the INCOMPLETE block or ALL_GAMES; always empty for ALL_GAMES and for a rule, which have no default).
     * {@code twitchatActionEnabled}: whether a Twitchat action is on for the event type of the line.
     * {@code group}: "live" for the lines of the live events (Game State Integration), null for the others.
     */
    public record EventLineDto(String scope, String kind, UUID ruleId, String label, boolean available,
                               boolean customized, List<DestinationRef> followsDefault, List<DestinationRef> routes,
                               boolean twitchatActionEnabled, String group) {
    }
}
