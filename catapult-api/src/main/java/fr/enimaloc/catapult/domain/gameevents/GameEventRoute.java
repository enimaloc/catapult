package fr.enimaloc.catapult.domain.gameevents;

import fr.enimaloc.catapult.domain.webhook.Webhook;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.util.UUID;

/** One destination of a {@link GameEventLine} (see V143). */
@Entity
@Table(name = "game_event_route")
@Getter
@Setter
public class GameEventRoute {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "line_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private GameEventLine line;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private EventDestination destination;

    /** The webhook of a {@link EventDestination#WEBHOOK} route; null for Twitchat. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "webhook_id")
    private Webhook webhook;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
