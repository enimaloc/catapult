package fr.enimaloc.catapult.domain.stream;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * A Twitch channel outside Catapult that raided a member and is watched until {@code watchUntil}, see V144. Rows are
 * written by the native upsert of the repository, which keeps the latest expiry.
 */
@Entity
@Table(name = "watched_raider")
@Getter
@Setter
@NoArgsConstructor
public class WatchedRaider {
    @Id
    @Column(name = "twitch_id", length = 64)
    private String twitchId;

    @Column(name = "login", nullable = false, length = 64)
    private String login;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "watch_until", nullable = false)
    private Instant watchUntil;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
}
