package fr.enimaloc.catapult.domain.twitchat;

public enum TwitchatNotificationEventType {
    CATEGORY_CHANGED_BY_CATAPULT,
    CATEGORY_CHANGED_MANUALLY,
    STREAM_STARTED,
    BOT_ENABLED,
    BOT_DISABLED,
    NO_GAME_DETECTED,
    /** A Catapult notification, for members who opted in to receiving them in Twitchat. */
    NOTIFICATION,
    /** Another Catapult member raided this one: what the raider streamed during their session. */
    RAIDED_BY_MEMBER,
    /** A channel outside Catapult raided this member: an approximate recap of its session, read from Helix. */
    RAIDED_BY_EXTERNAL,
    /** An achievement unlocked in the game played live. */
    ACHIEVEMENT_UNLOCKED,
    /** A stat of the game played live changed. */
    STAT_CHANGED,
    /** A stat of the game played live crossed one of the member's thresholds. */
    STAT_THRESHOLD_CROSSED,
    /** A match of the game played live ended. */
    MATCH_ENDED,
    // live game events (Game State Integration), named after their outbound type
    KILL_SCORED,
    PLAYER_DIED,
    ASSIST_MADE,
    MULTIKILL_SCORED,
    KILLSTREAK_REACHED,
    ROUND_WON,
    ROUND_LOST,
    MVP_EARNED,
    BOMB_PLANTED,
    BOMB_DEFUSED,
    BOMB_EXPLODED,
    CLUTCH_WON,
    OPENING_KILL,
    TEAMMATE_ACE,
    MATCH_STARTED,
    HERO_LEVEL_UP,
    ITEM_PURCHASED,
    ROSHAN_KILLED,
    AEGIS_PICKED_UP,
    TIP_RECEIVED,
    BUILDING_LOST,
    BUYBACK_USED
}
