package fr.enimaloc.catapult.repository.debug;

import fr.enimaloc.catapult.domain.debug.DebugExchange;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * The optional filters of a member's exchange list. Every predicate is ANDed onto the member's
 * {@code user_id}, so the (user_id, occurred_at DESC) index serves the range and the ordering.
 */
public final class DebugExchangeSpecs {

    /** HTTP status from which an exchange counts as failed; see {@link DebugExchange#isError()}. */
    private static final int FIRST_ERROR_STATUS = 400;

    private DebugExchangeSpecs() {
    }

    /**
     * @param outcome null (any), {@code true} for the exchanges {@link DebugExchange#isError()} calls
     *                errors (error set, or, but for what the browser recorded, an outgoing call without a
     *                status, not a WebSocket frame, or a status >= 400), {@code false} for the others
     */
    public static Specification<DebugExchange> matching(UUID userId, String service, DebugExchange.Direction direction,
                                                        Boolean outcome, Instant from, Instant to) {
        return matching(userId, new DebugExchangeCriteria(service, direction, outcome, from, to, null, null, null,
                null, null, null));
    }

    /** The member's exchanges that {@code criteria} keeps (see {@link DebugExchangeCriteria}). */
    public static Specification<DebugExchange> matching(UUID userId, DebugExchangeCriteria criteria) {
        String service = criteria.service();
        DebugExchange.Direction direction = criteria.direction();
        Boolean outcome = criteria.errorsOnly();
        Instant from = criteria.from();
        Instant to = criteria.to();
        return (root, query, cb) -> {
            List<Predicate> all = new ArrayList<>();
            all.add(cb.equal(root.get("userId"), userId));
            if (service != null) {
                all.add(cb.equal(root.get("service"), service));
            }
            if (direction != null) {
                all.add(cb.equal(root.get("direction"), direction));
            }
            if (from != null) {
                all.add(cb.greaterThanOrEqualTo(root.<Instant>get("occurredAt"), from));
            }
            if (to != null) {
                all.add(cb.lessThanOrEqualTo(root.<Instant>get("occurredAt"), to));
            }
            if (outcome != null) {
                // Every disjunct is true or false, never SQL NULL, so that not(error) keeps the successes.
                // The method is never null (a NOT NULL column).
                Predicate error = cb.or(cb.isNotNull(root.get("error")),
                        cb.and(cb.not(root.get("method").in(DebugExchange.CLIENT_METHODS)),
                                cb.or(cb.and(cb.isNull(root.get("status")),
                                                cb.notEqual(root.get("direction"), DebugExchange.Direction.IN),
                                                cb.notEqual(root.get("method"), DebugExchange.FRAME_METHOD)),
                                        cb.and(cb.isNotNull(root.get("status")),
                                                cb.greaterThanOrEqualTo(root.<Integer>get("status"),
                                                        FIRST_ERROR_STATUS)))));
                all.add(outcome ? error : cb.not(error));
            }
            DebugExchangeCriteria.StatusFilter status = criteria.status();
            if (status != null) {
                all.add(status.none() ? cb.isNull(root.get("status"))
                        : cb.between(root.<Integer>get("status"), status.from(), status.to()));
            }
            if (criteria.minDurationMs() != null) {
                all.add(cb.greaterThanOrEqualTo(root.<Long>get("durationMs"), criteria.minDurationMs()));
            }
            if (criteria.maxDurationMs() != null) {
                all.add(cb.lessThanOrEqualTo(root.<Long>get("durationMs"), criteria.maxDurationMs()));
            }
            if (criteria.method() != null) {
                all.add(cb.equal(root.get("method"), criteria.method()));
            }
            if (criteria.text() != null) {
                String pattern = "%" + escapeLike(criteria.text().toLowerCase(Locale.ROOT)) + "%";
                all.add(cb.or(cb.like(cb.lower(root.<String>get("url")), pattern, '\\'),
                        cb.like(cb.lower(cb.coalesce(root.<String>get("operation"), "")), pattern, '\\')));
            }
            if (criteria.filtered() != null) {
                all.add(cb.equal(root.get("filtered"), criteria.filtered()));
            }
            return cb.and(all.toArray(Predicate[]::new));
        };
    }

    /** {@code text} matched literally by a LIKE escaping with a backslash. */
    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }
}
