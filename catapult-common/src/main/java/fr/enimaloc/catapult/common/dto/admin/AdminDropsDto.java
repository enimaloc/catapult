package fr.enimaloc.catapult.common.dto.admin;

import java.time.Instant;
import java.util.List;

/**
 * The drops campaigns catapult-api last read from ttvdrops: {@code fetchedAt} null when never read, {@code stale}
 * when too old to be served to the channels (or never read), and the last refresh failure since a success.
 */
public record AdminDropsDto(List<AdminDropCampaignDto> campaigns, Instant fetchedAt, boolean stale, String lastError,
                            Instant lastErrorAt) {}
