package fr.enimaloc.catapult.domain.gsi;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/** A member's Game State Integration token: encrypted, so it can be shown again, and as its SHA-256 (hex). */
@Entity
@Table(name = "gsi_token")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class GsiToken {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "token_encrypted", nullable = false, columnDefinition = "TEXT")
    private String tokenEncrypted;

    @Column(name = "token_hash", nullable = false, unique = true, length = 64, columnDefinition = "CHAR(64)")
    private String tokenHash;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
