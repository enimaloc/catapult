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
    STATS_THRESHOLD_CROSSED("stats.threshold_crossed");

    private final String wireName;

    OutboundEventType(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    public static Optional<OutboundEventType> fromWire(String name) {
        return Arrays.stream(values()).filter(type -> type.wireName.equals(name)).findFirst();
    }
}
