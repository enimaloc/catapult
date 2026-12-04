package fr.enimaloc.catapult.domain.debug;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** One HTTP exchange (incoming or outgoing) recorded for a member in debug mode. */
@Entity
@Table(name = "debug_exchange")
@Getter
@Setter
public class DebugExchange {

    public enum Direction { IN, OUT }

    /**
     * The methods of the exchanges a member's browser recorded (OBS, Twitchat): their statuses are not HTTP ones (an
     * obs-websocket request status, 100 for a success, or none), and the browser sends an error for every failure.
     */
    public static final Set<String> CLIENT_METHODS = Set.of("OBS", "TWITCHAT");

    /** A WebSocket frame, sent or received: no answer comes with it, so it never has a status. */
    public static final String FRAME_METHOD = "WS";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 3)
    private Direction direction;

    @Column(nullable = false, length = 32)
    private String service;

    @Column(length = 128)
    private String operation;

    @Column(nullable = false, length = 16)
    private String method;

    @Column(nullable = false)
    private String url;

    @Column(name = "request_headers")
    private String requestHeaders;

    @Column(name = "request_body")
    private String requestBody;

    /** Null when no response came back (transport error). */
    private Integer status;

    @Column(name = "response_headers")
    private String responseHeaders;

    @Column(name = "response_body")
    private String responseBody;

    /** Hex of the request's wire bytes (binary protocols only), or a marker when it names another member. */
    @Column(name = "request_raw")
    private String requestRaw;

    @Column(name = "response_raw")
    private String responseRaw;

    private String error;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    /** true: a grouped call, only this member's share is recorded (request included). */
    @Column(nullable = false)
    private boolean filtered;

    @Column(name = "trace_id", length = 64)
    private String traceId;

    /**
     * An outgoing call failed when it got no status (no answer), a status from 400 on, or an error; an incoming
     * message (an EventSub one, a sign-in callback) has no status of its own and failed only when it has an error.
     * A WebSocket frame ({@link #FRAME_METHOD}) sent without a status is not a call: it too failed only when it has
     * an error. What the browser recorded ({@link #CLIENT_METHODS}) failed only when it has an error.
     */
    public boolean isError() {
        if (error != null) {
            return true;
        }
        if (CLIENT_METHODS.contains(method)) {
            return false;
        }
        if (status == null) {
            return direction != Direction.IN && !FRAME_METHOD.equals(method);
        }
        return status >= 400;
    }
}
