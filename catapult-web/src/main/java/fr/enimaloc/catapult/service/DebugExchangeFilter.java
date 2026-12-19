package fr.enimaloc.catapult.service;

import java.time.Instant;

/**
 * What the admin narrows a debugged member's exchanges to; every field is optional (null = no filter).
 *
 * @param status        a code ({@code 404}), a class ({@code 4xx}) or {@code none}
 * @param minDurationMs at least this long
 * @param maxDurationMs at most this long
 * @param method        the method, exactly
 * @param q             looked for, ignoring case, in the URL and the operation
 * @param filtered      true: only the members' shares of a grouped call, false: none of them
 */
public record DebugExchangeFilter(String service, String direction, String outcome, Instant from, Instant to,
                                  String status, Long minDurationMs, Long maxDurationMs, String method, String q,
                                  Boolean filtered) {

    public DebugExchangeFilter(String service, String direction, String outcome, Instant from, Instant to) {
        this(service, direction, outcome, from, to, null, null, null, null, null, null);
    }
}
