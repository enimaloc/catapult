package fr.enimaloc.catapult.service.webhook;

/** A webhook's host resolves to an address Catapult never calls (private, loopback…), or does not resolve. */
public class BlockedAddressException extends RuntimeException {

    public BlockedAddressException(String message) {
        super(message);
    }
}
