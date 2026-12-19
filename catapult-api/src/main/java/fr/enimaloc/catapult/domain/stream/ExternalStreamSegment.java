package fr.enimaloc.catapult.domain.stream;

import fr.enimaloc.catapult.service.stream.RecapPeriod;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

/**
 * A period of a watched raider's live spent on one Twitch category, see V144. A null category means it was not known
 * yet, a null end that the period is still running.
 */
@Entity
@Table(name = "external_stream_segment")
@Getter
@Setter
@NoArgsConstructor
public class ExternalStreamSegment implements RecapPeriod {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "twitch_id", nullable = false, length = 64)
    private String twitchId;

    @Column(name = "stream_id", nullable = false, length = 64)
    private String streamId;

    @Column(name = "category_id", length = 64)
    private String categoryId;

    @Column(name = "category_name")
    private String categoryName;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    /** No game is detected outside Catapult. */
    @Override
    public String getGameName() {
        return null;
    }
}
