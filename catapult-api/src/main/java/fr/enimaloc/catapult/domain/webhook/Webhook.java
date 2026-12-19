package fr.enimaloc.catapult.domain.webhook;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.util.Arrays;
import java.util.UUID;

/** An endpoint of a member that receives their channel's events (see V139). */
@Entity
@Table(name = "webhook")
@Getter
@Setter
public class Webhook {

    /** {@link #events} subscribing to every event, those added later included. */
    public static final String ALL_EVENTS = "*";
    /** {@link #disabledReason} of a webhook Catapult disabled after too many failed deliveries in a row. */
    public static final String DISABLED_FAILURES = "FAILURES";

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Column(nullable = false, length = 80)
    private String name;

    /** The URL, encrypted: never shown again once saved. */
    @Column(name = "url_enc", nullable = false, columnDefinition = "text")
    private String urlEnc;

    /** The URL's host, the only part shown and logged. */
    @Column(name = "url_host", nullable = false)
    private String urlHost;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private WebhookFormat format;

    @Column(name = "secret_enc", nullable = false, columnDefinition = "text")
    private String secretEnc;

    /** {@link #ALL_EVENTS} or comma-separated public event names. */
    @Column(nullable = false, columnDefinition = "text")
    private String events;

    /** A Discord webhook's own message above the embed, with variables; null: none. */
    @Column(name = "discord_content", length = 2000)
    private String discordContent;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "consecutive_failures", nullable = false)
    private int consecutiveFailures;

    /** Why Catapult disabled it ({@link #DISABLED_FAILURES}); null when the member did, or when enabled. */
    @Column(name = "disabled_reason", length = 32)
    private String disabledReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * Whether its global subscription covers the channel event named {@code eventName} (its public name). A game
     * event is never covered, not even by {@link #ALL_EVENTS}: it reaches a webhook only through a rule.
     */
    public boolean subscribesTo(String eventName) {
        if (OutboundEventType.isGameEventWire(eventName)) {
            return false;
        }
        if (ALL_EVENTS.equals(events)) {
            return true;
        }
        return Arrays.stream(events.split(",")).map(String::trim).anyMatch(eventName::equals);
    }
}
