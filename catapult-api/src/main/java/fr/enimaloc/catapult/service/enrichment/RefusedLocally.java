package fr.enimaloc.catapult.service.enrichment;

/**
 * A failure that happened before any request was sent: a limiter that had no slot free, a budget or a share spent,
 * a site paused after a 429. Nothing reached the upstream, so trying again soon costs it nothing.
 */
public interface RefusedLocally {
}
