package fr.enimaloc.catapult.repository.debug;

import fr.enimaloc.catapult.domain.debug.DebugExchange;

import java.time.Instant;

/**
 * The optional filters of a member's exchange list, each null when unset.
 *
 * @param service       the service, exactly
 * @param direction     IN or OUT
 * @param errorsOnly    true for the exchanges {@link DebugExchange#isError()} calls errors, false for the others
 * @param from          from this instant, inclusive
 * @param to            up to this instant, inclusive
 * @param status        the status: a code ({@code 404}), a class ({@code 4xx}) or {@code none} (no status)
 * @param minDurationMs at least this long
 * @param maxDurationMs at most this long
 * @param method        the method, exactly ({@code GET}, {@code WS}...)
 * @param text          found, ignoring case, in the URL or the operation
 * @param filtered      true for the members' shares of a grouped call, false for the others
 */
public record DebugExchangeCriteria(String service, DebugExchange.Direction direction, Boolean errorsOnly,
                                    Instant from, Instant to, StatusFilter status, Long minDurationMs,
                                    Long maxDurationMs, String method, String text, Boolean filtered) {

    public static final DebugExchangeCriteria NONE =
            new DebugExchangeCriteria(null, null, null, null, null, null, null, null, null, null, null);

    /** A status to match: {@code from}..{@code to} inclusive, or no status at all when {@code none}. */
    public record StatusFilter(boolean none, int from, int to) {

        /** A code ({@code 404}), a class ({@code 4xx}, any case) or {@code none}; IllegalArgumentException otherwise. */
        public static StatusFilter parse(String text) {
            String s = text.trim().toLowerCase(java.util.Locale.ROOT);
            if (s.equals("none")) {
                return new StatusFilter(true, 0, 0);
            }
            if (s.matches("[1-5]xx")) {
                int base = (s.charAt(0) - '0') * 100;
                return new StatusFilter(false, base, base + 99);
            }
            if (s.matches("\\d{3}")) {
                int code = Integer.parseInt(s);
                return new StatusFilter(false, code, code);
            }
            throw new IllegalArgumentException("Unknown status " + text);
        }
    }
}
