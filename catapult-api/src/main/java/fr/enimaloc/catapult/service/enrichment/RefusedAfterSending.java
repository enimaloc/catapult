package fr.enimaloc.catapult.service.enrichment;

/**
 * A local refusal ({@link RefusedLocally}) that came after the same reading had already sent a request: trying again
 * would send that request again, so the reading is not refused locally and waits for its cadence.
 */
public class RefusedAfterSending extends RuntimeException {

    public RefusedAfterSending(RuntimeException cause) {
        super(cause.getMessage(), cause);
    }

    /** {@code failure} as it is, or wrapped when a request was already {@code sent} and it is a local refusal. */
    public static RuntimeException ifSent(boolean sent, RuntimeException failure) {
        return sent && RefusedLocally.refused(failure) ? new RefusedAfterSending(failure) : failure;
    }
}
