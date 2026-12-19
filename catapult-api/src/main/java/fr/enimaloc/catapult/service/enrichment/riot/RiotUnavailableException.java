package fr.enimaloc.catapult.service.enrichment.riot;

import fr.enimaloc.catapult.service.enrichment.RefusedLocally;

/**
 * The Riot API cannot be read right now (down, refusing, rate limited, no key, garbled or wrong-shaped answer):
 * never "nothing there". The message never carries a key nor a response body.
 */
public class RiotUnavailableException extends RuntimeException {

    public RiotUnavailableException(String message) {
        super(message);
    }

    /** The Riot limiter gave no slot (or the site is paused): nothing was sent. */
    public static class NotSent extends RiotUnavailableException implements RefusedLocally {

        public NotSent(String message) {
            super(message);
        }
    }
}
