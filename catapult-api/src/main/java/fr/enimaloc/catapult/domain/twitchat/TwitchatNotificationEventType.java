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
    /** An achievement unlocked in the game played live. */
    ACHIEVEMENT_UNLOCKED,
    /** A stat of the game played live changed. */
    STAT_CHANGED,
    /** A stat of the game played live crossed one of the member's thresholds. */
    STAT_THRESHOLD_CROSSED,
    /** A match of the game played live ended. */
    MATCH_ENDED
}
