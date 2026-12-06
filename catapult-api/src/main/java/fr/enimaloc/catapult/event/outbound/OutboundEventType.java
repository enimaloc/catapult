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
    MATCH_ENDED("match.ended"),
    // live game events, read from the game itself while it is played (Game State Integration)
    KILL_SCORED("kill.scored", true),
    PLAYER_DIED("player.died", true),
    ASSIST_MADE("assist.made", true),
    MULTIKILL_SCORED("multikill.scored", true),
    KILLSTREAK_REACHED("killstreak.reached", true),
    ROUND_WON("round.won", true),
    ROUND_LOST("round.lost", true),
    MVP_EARNED("mvp.earned", true),
    BOMB_PLANTED("bomb.planted", true),
    BOMB_DEFUSED("bomb.defused", true),
    BOMB_EXPLODED("bomb.exploded", true),
    CLUTCH_WON("clutch.won", true),
    OPENING_KILL("opening.kill", true),
    TEAMMATE_ACE("teammate.ace", true),
    MATCH_STARTED("match.started", true),
    HERO_LEVEL_UP("hero.level_up", true),
    ITEM_PURCHASED("item.purchased", true),
    ROSHAN_KILLED("roshan.killed", true),
    AEGIS_PICKED_UP("aegis.picked_up", true),
    TIP_RECEIVED("tip.received", true),
    BUILDING_LOST("building.lost", true),
    BUYBACK_USED("buyback.used", true);

    private final String wireName;
    private final boolean live;

    OutboundEventType(String wireName) {
        this(wireName, false);
    }

    OutboundEventType(String wireName, boolean live) {
        this.wireName = wireName;
        this.live = live;
    }

    /** Whether it is a game event: routed by its rules, never by a webhook's global subscription. */
    public boolean gameEvent() {
        return live || this == ACHIEVEMENT_UNLOCKED || this == STATS_CHANGED || this == STATS_THRESHOLD_CROSSED
                || this == MATCH_ENDED;
    }

    /** Whether it is a live game event, read from the game while it is played (each has its own card line). */
    public boolean live() {
        return live;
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
