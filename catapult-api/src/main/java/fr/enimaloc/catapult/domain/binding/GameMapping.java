package fr.enimaloc.catapult.domain.binding;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * An admin's Twitch category for a detected game (platform + its ID), for every streamer: it wins over the IGDB
 * resolution, never over a streamer's MANUAL choice. The bindings that follow it have the MAPPED status.
 */
@Entity
@Table(name = "game_mapping")
@Getter
@Setter
public class GameMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false)
    private GameBinding.SourceType sourceType;

    @Column(name = "source_id", nullable = false)
    private String sourceId;

    /** null (with {@link #twitchGameName}) only when {@link #ignoredByDefault}: the bindings keep IGDB's category. */
    @Column(name = "twitch_game_id")
    private String twitchGameId;

    @Column(name = "twitch_game_name")
    private String twitchGameName;

    /** true: the game's bindings are ignored, but those whose streamer chose ({@link GameBinding#isIgnoredOverride}). */
    @Column(name = "ignored_by_default", nullable = false)
    private boolean ignoredByDefault = false;

    /** The IGDB game this source is pinned to; null: resolved as without a mapping. */
    @Column(name = "igdb_id")
    private String igdbId;

    /** false: the bindings keep IGDB's CCLs; true: they get {@link #ccls}, even when empty. */
    @Column(name = "ccls_overridden", nullable = false)
    private boolean cclsOverridden = false;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
        name = "game_mapping_ccl",
        joinColumns = @JoinColumn(name = "mapping_id")
    )
    @Column(name = "ccl")
    private Set<String> ccls = new HashSet<>();

    /** Same as {@link #cclsOverridden}, for the TWs; a streamer's own TWs (twOverride) still win. */
    @Column(name = "tws_overridden", nullable = false)
    private boolean twsOverridden = false;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
        name = "game_mapping_tw",
        joinColumns = @JoinColumn(name = "mapping_id")
    )
    @Column(name = "tw")
    private Set<String> tws = new HashSet<>();

    /**
     * false: the game's events are read from the sources Catapult picks after where it was detected; true: from
     * {@link #eventProviders} only (provider wire names), even none.
     */
    @Column(name = "event_providers_overridden", nullable = false)
    private boolean eventProvidersOverridden = false;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
        name = "game_mapping_event_provider",
        joinColumns = @JoinColumn(name = "mapping_id")
    )
    @Column(name = "provider")
    private Set<String> eventProviders = new HashSet<>();

    /**
     * true (a Steam game only): its streamers are advised to make it private on Steam, which then stops reporting it
     * as the game being played; changes nothing in the detection.
     */
    @Column(name = "steam_private_advised", nullable = false)
    private boolean steamPrivateAdvised = false;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** The admin who last saved it. */
    @Column(name = "updated_by")
    private UUID updatedBy;

    /** Whether it sets its bindings' category, else they keep IGDB's (an ignore-only mapping). */
    public boolean hasCategory() {
        return twitchGameId != null;
    }
}
