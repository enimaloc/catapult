package fr.enimaloc.catapult.domain.template;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * The live stream of a channel as the event messages see it, see V145. A flag is false when it is not known (a
 * category changed by hand says nothing of the binding applied).
 */
@Entity
@Table(name = "stream_template_state")
@Getter
@Setter
@NoArgsConstructor
public class StreamTemplateState {
    @Id
    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "game_name")
    private String gameName;

    /** The Twitch category's id, what the running drops are looked up by. */
    @Column(name = "category_id", length = 64)
    private String categoryId;

    @Column(name = "category")
    private String category;

    /** The title the stream has on Twitch, as last known. */
    @Column(name = "title")
    private String title;

    @Column(name = "mature", nullable = false)
    private boolean mature;

    @Column(name = "is_custom", nullable = false)
    private boolean custom;

    @Column(name = "is_incomplete", nullable = false)
    private boolean incomplete;

    @Column(name = "has_tw", nullable = false)
    private boolean tw;

    @Column(name = "is_no_game", nullable = false)
    private boolean noGame;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    public StreamTemplateState(UUID userId) {
        this.userId = userId;
    }
}
