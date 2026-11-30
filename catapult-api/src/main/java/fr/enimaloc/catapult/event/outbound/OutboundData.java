package fr.enimaloc.catapult.event.outbound;

import fr.enimaloc.catapult.service.stream.SessionRecap;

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

    record None() implements OutboundData {
    }
}
