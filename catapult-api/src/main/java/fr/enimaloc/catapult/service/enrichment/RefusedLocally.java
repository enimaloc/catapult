package fr.enimaloc.catapult.service.enrichment;

/**
 * A failure that happened before any request was sent: a limiter that had no slot free, a budget or a share spent,
 * a site paused after a 429. Nothing reached the upstream, so trying again soon costs it nothing.
 * <p>
 * A reading is refused locally only when it sent no direct request before the refusal: a reading that already asked
 * something (Chess.com's archive before Lichess refused, Riot's match ids before a detail was refused, osu!'s plays
 * before the stats were refused) would ask it again, so its refusal is wrapped in a {@link RefusedAfterSending}
 * ({@link RefusedAfterSending#ifSent}). Reads through the enrichment cache are not counted: trying again finds them
 * cached.
 */
public interface RefusedLocally {

    /**
     * Whether {@code failure}, or one of its causes, is a refusal before sending; a {@link RefusedAfterSending} met
     * first says no.
     */
    static boolean refused(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof RefusedAfterSending) {
                return false;
            }
            if (t instanceof RefusedLocally) {
                return true;
            }
        }
        return false;
    }
}
