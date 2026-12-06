package fr.enimaloc.catapult.domain.gameevents;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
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

/** A customized line of event destinations: its routes are exactly where its events go (see V143). */
@Entity
@Table(name = "game_event_line")
@Getter
@Setter
public class GameEventLine {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private UserAccount user;

    /** The card of a {@link EventScope#BINDING} line; null otherwise. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "binding_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private GameBinding binding;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private EventScope scope;

    @Enumerated(EnumType.STRING)
    @Column(name = "line", nullable = false, length = 16)
    private EventLineKind kind;

    /** The rule of a {@link EventLineKind#RULE} line; null otherwise. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rule_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private GameEventRule rule;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
