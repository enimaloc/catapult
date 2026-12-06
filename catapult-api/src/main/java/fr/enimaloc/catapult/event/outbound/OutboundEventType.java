package fr.enimaloc.catapult.event.outbound;

import java.util.Arrays;
import java.util.Optional;

/** A channel event Catapult sends out (Twitchat, webhooks), with its public name: a contract, never renamed. */
public enum OutboundEventType {
    CATEGORY_CHANGED_BY_CATAPULT("category.changed_by_catapult"),
    CATEGORY_CHANGED_MANUALLY("category.changed_manually"),
    STREAM_STARTED("stream.started"),
    BOT_ENABLED("bot.enabled"),
    BOT_DISABLED("bot.disabled"),
    NO_GAME_DETECTED("game.none_detected"),
    RAIDED_BY_MEMBER("raid.received_from_member"),
    ACHIEVEMENT_UNLOCKED("achievement.unlocked"),
    STATS_CHANGED("stats.changed"),
    STATS_THRESHOLD_CROSSED("stats.threshold_crossed"),
    MATCH_ENDED("match.ended");

    private final String wireName;

    OutboundEventType(String wireName) {
        this.wireName = wireName;
    }

    /** Whether it is a game event: routed by its rules, never by a webhook's global subscription. */
    public boolean gameEvent() {
        return this == ACHIEVEMENT_UNLOCKED || this == STATS_CHANGED || this == STATS_THRESHOLD_CROSSED
                || this == MATCH_ENDED;
    }

    /** Whether {@code wireName} names a game event. */
    public static boolean isGameEventWire(String wireName) {
        return fromWire(wireName).map(OutboundEventType::gameEvent).orElse(false);
    }

    public String wireName() {
        return wireName;
    }

    public static Optional<OutboundEventType> fromWire(String name) {
        return Arrays.stream(values()).filter(type -> type.wireName.equals(name)).findFirst();
    }
}
