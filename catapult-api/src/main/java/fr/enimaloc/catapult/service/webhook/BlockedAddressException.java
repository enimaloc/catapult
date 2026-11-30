package fr.enimaloc.catapult.service.webhook;

/** A webhook's host resolves to an address Catapult never calls (private, loopback…), or does not resolve. */
public class BlockedAddressException extends RuntimeException {

    public static final String UNKNOWN_HOST = "unknown host";
    public static final String BLOCKED_ADDRESS = "blocked address";

    public BlockedAddressException(String message) {
        super(message);
    }

    /** A private address never becomes a public one; an unknown host may resolve later. */
    public boolean permanent() {
        return BLOCKED_ADDRESS.equals(getMessage());
    }
}
