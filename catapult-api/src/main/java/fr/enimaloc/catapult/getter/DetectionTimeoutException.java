package fr.enimaloc.catapult.getter;

import java.net.SocketTimeoutException;
import java.net.http.HttpTimeoutException;
import java.util.concurrent.TimeoutException;

/**
 * A getter's provider did not answer in time (or said it was unavailable): its silence says nothing about
 * what the user is playing, so the detection cycle drops its answer instead of reading it as "no game".
 */
public class DetectionTimeoutException extends RuntimeException {

    /** Whether the provider could not be read at all (timeout, 503, 429), as opposed to a title it could not name. */
    private final boolean unreachable;

    public DetectionTimeoutException(String provider, Throwable cause) {
        this(provider, "did not answer in time", cause);
    }

    protected DetectionTimeoutException(String provider, String reason, Throwable cause) {
        this(provider, reason, cause, true);
    }

    private DetectionTimeoutException(String provider, String reason, Throwable cause, boolean unreachable) {
        super(provider + " " + reason, cause);
        this.unreachable = unreachable;
    }

    /** False for {@link #unidentified}: the provider answered, only the title could not be named. */
    public boolean unreachable() {
        return unreachable;
    }

    /** The provider answered but declared itself unavailable (503): just as uninformative as a timeout. */
    public static DetectionTimeoutException unavailable(String provider, Throwable cause) {
        return new DetectionTimeoutException(provider, "is unavailable", cause);
    }

    /**
     * The provider says something is being played but names nothing the detection can look up: guessing would switch
     * the channel to an unknown game, so the pass is dropped just like a timeout.
     */
    public static DetectionTimeoutException unidentified(String provider, String what) {
        return new DetectionTimeoutException(provider, "could not identify " + what, null, false);
    }

    /** Whether {@code e}, or anything it wraps, is a timeout (a future's, a socket's or the HTTP client's). */
    public static boolean isTimeout(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof DetectionTimeoutException || t instanceof TimeoutException
                || t instanceof SocketTimeoutException || t instanceof HttpTimeoutException) {
                return true;
            }
        }
        return false;
    }
}
