package fr.enimaloc.catapult.domain.enrichment;

import java.time.Instant;

/** A {@link GameEnrichmentCacheEntry} without its payload, as the admin cache inspector lists it. */
public record GameEnrichmentCacheRow(String source, String lookupKey, Instant fetchedAt, boolean absent) {
}
