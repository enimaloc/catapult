package fr.enimaloc.catapult.common.dto.admin;

import java.time.Instant;
import java.util.List;

/**
 * A Twitch drops campaign in the admin drops tab; a restricted one runs for {@code allowedChannelCount} channels,
 * {@code memberLogins} being the Catapult members among them (sorted).
 */
public record AdminDropCampaignDto(String id, String name, String gameId, String gameName, Instant startAt,
                                   Instant endAt, String detailsUrl, String imageUrl, boolean restricted,
                                   int allowedChannelCount, List<String> memberLogins) {}
