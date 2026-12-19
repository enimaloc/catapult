package fr.enimaloc.catapult.domain.gameevents;

import fr.enimaloc.catapult.event.outbound.OutboundEventType;

/**
 * The kind of event a line routes; {@link #RULE} is one stat rule of a game card (its line carries the rule). The
 * live kinds (Game State Integration) are named after their {@link OutboundEventType}.
 */
public enum EventLineKind {
    MATCH_ENDED, ACHIEVEMENTS, NOTABLE_STATS, RULE,
    KILL_SCORED, PLAYER_DIED, ASSIST_MADE, MULTIKILL_SCORED, KILLSTREAK_REACHED, ROUND_WON, ROUND_LOST, MVP_EARNED,
    BOMB_PLANTED, BOMB_DEFUSED, BOMB_EXPLODED, CLUTCH_WON, OPENING_KILL, TEAMMATE_ACE, MATCH_STARTED, HERO_LEVEL_UP,
    ITEM_PURCHASED, ROSHAN_KILLED, AEGIS_PICKED_UP, TIP_RECEIVED, BUILDING_LOST, BUYBACK_USED;

    /** Whether it routes a live event type. */
    public boolean live() {
        return ordinal() > RULE.ordinal();
    }

    /** The line of a live type, or {@link #MATCH_ENDED} for a match end; no other type has a line of its own. */
    public static EventLineKind of(OutboundEventType type) {
        if (type == OutboundEventType.MATCH_ENDED) {
            return MATCH_ENDED;
        }
        if (!type.live()) {
            throw new IllegalArgumentException("No line of its own for " + type);
        }
        return valueOf(type.name());
    }
}
