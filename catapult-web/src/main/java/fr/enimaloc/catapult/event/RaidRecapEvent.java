package fr.enimaloc.catapult.event;

import fr.enimaloc.catapult.common.event.ChannelEvents;

import java.util.List;

/**
 * The channel was raided by {@code raider}, whose stream {@code lines} sum up: the owner's alone (never sent to a
 * moderator's stream), shown by their OBS dock when no Twitchat is there to show it. {@code external} when the raider
 * isn't a member, {@code premiumHint} when a free member gets the one-line preview.
 */
public record RaidRecapEvent(String username, String raider, boolean external, List<ChannelEvents.RecapLine> lines,
                             String total, boolean premiumHint) implements ChannelUpdatedEvent {
}
