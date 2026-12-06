package fr.enimaloc.catapult.service.enrichment.chess;

import fr.enimaloc.catapult.service.enrichment.RefusedLocally;

/**
 * Chess.com or Lichess cannot be read right now (down, refusing, rate limited, redirecting, garbled or wrong-shaped
 * answer): never "nothing there". The message never carries a response body.
 */
public class ChessUnavailableException extends RuntimeException {

    public ChessUnavailableException(String message) {
        super(message);
    }

    /** The chess site limiter gave no slot (or the site is paused): nothing was sent. */
    public static class NotSent extends ChessUnavailableException implements RefusedLocally {

        public NotSent(String message) {
            super(message);
        }
    }
}
