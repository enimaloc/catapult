package fr.enimaloc.catapult.domain.gameevents;

import fr.enimaloc.catapult.domain.binding.GameBinding;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A rule of a game card (see V140). */
@Entity
@Table(name = "game_event_rule")
@Getter
@Setter
public class GameEventRule {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "binding_id", nullable = false)
    private GameBinding binding;

    @Column(nullable = false, length = 32)
    private String provider;

    @Column(name = "stat_key", nullable = false, length = 128)
    private String statKey;

    @Column(precision = 20, scale = 4)
    private BigDecimal threshold;

    @Column(length = 8)
    private String direction;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
