package fr.enimaloc.catapult.event.outbound;

import fr.enimaloc.catapult.service.stream.SessionRecap;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;

/** What an {@link OutboundEvent} carries, by shape. */
public sealed interface OutboundData {

    /** A Twitch category: its id and name, with its IGDB id and box art when Catapult knows them (else null). */
    record GameRef(String twitchId, String name, String igdbId, String coverUrl) {
    }

    /** The category is now {@code game}; {@code previous} is null when none was known. */
    record CategoryChange(GameRef game, GameRef previous) implements OutboundData {
    }

    /** Another member raided the channel, after the session {@code recap}. */
    record Raid(String raiderLogin, String raiderDisplayName, SessionRecap recap) implements OutboundData {
    }

    /** An achievement of the game played, on {@code provider} (its public name, e.g. {@code steam}). */
    record AchievementUnlocked(GameRef game, String provider, AchievementInfo achievement) implements OutboundData {
    }

    /** A stat of the game played changed on {@code provider}. */
    record StatChanged(GameRef game, String provider, StatDelta stat) implements OutboundData {
    }

    /** A stat crossed a member's {@code threshold}, going {@code up} or {@code down}. */
    record ThresholdCrossed(GameRef game, String provider, StatDelta stat, BigDecimal threshold, String direction)
            implements OutboundData {
    }

    /** A match of the game played ended on {@code provider}; {@code detail} holds what its provider tells of it. */
    record MatchEnded(GameRef game, String provider, String matchId, String result, Instant endedAt,
                      Integer durationSeconds, String summary, Map<String, Object> detail) implements OutboundData {
    }

    /**
     * A live event of the game played, read from the game itself on {@code provider}: its French {@code summary} and
     * its flat {@code detail} fields (camelCase keys). Its type is the event's.
     */
    record LiveGameEvent(GameRef game, String provider, String summary, Map<String, Object> detail)
            implements OutboundData {
    }

    /**
     * A finished match: {@code result} is {@code win}, {@code loss}, {@code draw} or null when unknown; the
     * duration is null when unknown; {@code detail} carries flat provider fields (champion, kda, lpDelta...).
     */
    record MatchInfo(String matchId, String result, Instant endedAt, Integer durationSeconds, String summary,
                     Map<String, Object> detail) {
    }

    /** An unlocked achievement; rarity (percent of players), points and unlock time are null when unknown. */
    record AchievementInfo(String id, String name, String description, String iconUrl, BigDecimal rarity,
                           Integer points, Instant unlockedAt) {

        /** The rarity as people read it ("4,2 %"), empty when unknown. */
        public String rarityText() {
            return rarity == null ? "" : String.format(Locale.FRANCE, "%.1f %%", rarity);
        }
    }

    /** A stat's two readings, as shown and, when it is a number, as a number (else null). */
    record StatDelta(String key, String name, String oldValue, String newValue, BigDecimal oldNumber,
                     BigDecimal newNumber) {
    }

    record None() implements OutboundData {
    }
}
