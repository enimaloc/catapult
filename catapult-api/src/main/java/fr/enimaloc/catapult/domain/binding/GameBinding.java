package fr.enimaloc.catapult.domain.binding;

import fr.enimaloc.catapult.domain.account.UserAccount;

import jakarta.persistence.*;
import org.hibernate.annotations.DynamicUpdate;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/*
 * Its changed columns only: a copy held by a long transaction (the INCOMPLETE refresh) never writes back what another
 * one saved meanwhile, a streamer's "done" for the Steam private advice included.
 */
@DynamicUpdate
@Entity
@Table(name = "game_binding")
@Getter
@Setter
public class GameBinding {

    public enum SourceType {
        STEAM, XBOX, BATTLENET, MANUAL, MINECRAFT, ANKAMA, EPIC
    }

    public enum Status {
        AUTO, MANUAL, INCOMPLETE,
        /** Category set by an admin game mapping ({@link GameMapping}); complete, like AUTO. */
        MAPPED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserAccount user;

    @Column(name = "source_id")
    private String sourceId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false)
    private SourceType sourceType;

    @Column(name = "source_name", nullable = false)
    private String sourceName;

    @Column(name = "twitch_game_id")
    private String twitchGameId;

    @Column(name = "twitch_game_name")
    private String twitchGameName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private boolean ignored = false;

    /** true: the streamer chose {@link #ignored} by hand, an admin mapping's ignore no longer changes it. */
    @Column(name = "ignored_override", nullable = false)
    private boolean ignoredOverride = false;

    @Column(name = "ccl_enabled", nullable = false)
    private boolean cclEnabled = true;

    // a page of bindings reads every binding's CCLs in one query, not one per binding
    @ElementCollection(fetch = FetchType.EAGER)
    @BatchSize(size = 100)
    @CollectionTable(
        name = "binding_ccl",
        joinColumns = @JoinColumn(name = "binding_id")
    )
    @Column(name = "ccl")
    private Set<String> ccls = new HashSet<>();

    // the extension layout of this binding, read with the CCLs
    @ElementCollection(fetch = FetchType.EAGER)
    @BatchSize(size = 100)
    @CollectionTable(
        name = "binding_extension_slot",
        joinColumns = @JoinColumn(name = "binding_id")
    )
    private Set<ExtensionSlotSetting> extensionSlots = new HashSet<>();

    @Column(name = "tw_enabled", nullable = false)
    private boolean twEnabled = true;

    @Column(name = "tw_override", nullable = false)
    private boolean twOverride = false;

    @ElementCollection(fetch = FetchType.EAGER)
    @BatchSize(size = 100)
    @CollectionTable(
        name = "binding_tw",
        joinColumns = @JoinColumn(name = "binding_id")
    )
    @Column(name = "tw")
    private Set<String> tws = new HashSet<>();

    /** This game's own stream title, winning over the channel-wide one; null: the channel-wide one. */
    @Column(length = 500)
    private String title;

    /**
     * What a title's {@code {{GAME}}} stands for on a transient binding (a fallback, a custom binding), never
     * saved; null: the source name, the detected game's.
     */
    @Transient
    private String gameName;

    /** When its streamer was last told to make the game private on Steam (its mapping advises it); null: never. */
    @Column(name = "steam_private_notified_at")
    private Instant steamPrivateNotifiedAt;

    /** When its streamer said the game is now private on Steam; null: not said, or Steam reported it since. */
    @Column(name = "steam_private_acknowledged_at")
    private Instant steamPrivateAcknowledgedAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * The source id of the game this binding is a variant of: a Battle.net variant is {@code <fourcc>:<key>}
     * ({@code WoW:Forever}), its parent {@code WoW}. Null for any other binding.
     */
    public String parentSourceId() {
        if (sourceType != SourceType.BATTLENET || sourceId == null) return null;
        int colon = sourceId.indexOf(':');
        if (colon <= 0 || colon == sourceId.length() - 1) return null;
        return sourceId.substring(0, colon);
    }
}
