package fr.enimaloc.catapult.service.template;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.binding.CustomBinding;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.template.StreamTemplateState;
import fr.enimaloc.catapult.repository.account.UserSettingsRepository;
import fr.enimaloc.catapult.repository.template.StreamTemplateStateRepository;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.category.CategoryChain;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Set;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * What is remembered of each live channel's stream for the event messages ({@link StreamTemplateState}): written
 * when Catapult applies a category and when Twitch reports the channel updated, removed when the stream ends. A
 * channel not live has no state: nothing is recorded for it. Reads are kept {@value #READ_TTL_MILLIS} ms per channel,
 * so a burst of events reads the row once; every write drops the kept copy.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StreamTemplateStates {

    static final long READ_TTL_MILLIS = 1_000;
    /** Above this many kept reads, a read first drops the expired ones. */
    private static final int PURGE_ABOVE = 256;

    private record Read(Optional<StreamTemplateState> state, long atNanos) {}

    private final StreamTemplateStateRepository repository;
    private final UserSettingsRepository settingsRepository;
    private final StreamStateService streamStateService;

    private final Map<UUID, Read> reads = new ConcurrentHashMap<>();
    /** The clock of the reads' age; replaced by a test. */
    LongSupplier nanos = System::nanoTime;

    /** The state of {@code userId}'s live stream, empty when it is not live (or nothing is known yet). */
    public Optional<StreamTemplateState> find(UUID userId) {
        long now = nanos.getAsLong();
        Read kept = reads.get(userId);
        if (kept != null && !expired(kept, now)) return kept.state();
        if (reads.size() >= PURGE_ABOVE) reads.values().removeIf(read -> expired(read, now));
        Optional<StreamTemplateState> state = repository.findById(userId);
        reads.put(userId, new Read(state, now));
        return state;
    }

    private static boolean expired(Read read, long now) {
        return now - read.atNanos() >= READ_TTL_MILLIS * 1_000_000;
    }

    /**
     * Twitch reports the channel updated: its {@code title} and category, and the content labels, {@code mature} when
     * one is switched on. A category that is not the one remembered was changed by hand, or is about to be
     * described by what Catapult applied: its game is the category's name and the binding's flags are unknown
     * (decided in the upsert itself, see the repository).
     */
    public void recordChannelUpdate(UserAccount user, String title, String categoryId, String categoryName,
                                    boolean mature) {
        write(user, true, () -> repository.upsertChannelUpdate(user.getId(), title, categoryId, categoryName, mature,
                Instant.now()));
    }

    /**
     * The stream is about to be announced live: what the channel has now, written before it is marked live (the
     * messages of the start read it) hence without the live check. A row left by a stream that then never goes live
     * is removed by the next stream end, or replaced by the next start.
     */
    public void seedGoLive(UserAccount user, String title, String categoryId, String categoryName, boolean mature) {
        write(user, false, () -> repository.upsertChannelUpdate(user.getId(), title, categoryId, categoryName, mature,
                Instant.now()));
    }

    /** Catapult applied {@code binding}: its game and category, its flags, whether it sends a content label. */
    public void recordCategoryApplied(UserAccount user, GameBinding binding) {
        if (!streamStateService.isLive(user)) return;
        UserSettings settings;
        try {
            settings = settingsRepository.findById(user.getId()).orElse(null);
        } catch (RuntimeException e) {
            log.warn("Could not read the settings of user {} for the stream state: {}", user.getId(), e.getMessage());
            return;
        }
        String source = binding.getSourceName();
        boolean noGame = CategoryChain.NO_GAME_FALLBACK_SOURCE.equals(source);
        String game = binding.getGameName() != null ? binding.getGameName() : source;
        // As the PATCH builds its labels: the member's switch on (or no settings), the binding's own, and the
        // member's blocklist applied to a persisted binding only (a synthetic fallback, without an id, bypasses it)
        Set<String> blocked = settings != null && binding.getId() != null ? settings.getBlockedCcls() : Set.of();
        boolean cclSent = (settings == null || settings.isCclFeatureEnabled()) && binding.isCclEnabled()
                && binding.getCcls().stream().anyMatch(id -> !blocked.contains(id));
        boolean tw = binding.isTwEnabled() && settings != null && settings.isTwFeatureEnabled()
                && !binding.getTws().isEmpty();
        boolean custom = source != null && source.startsWith(CustomBinding.SOURCE_NAME_PREFIX);
        boolean incomplete = CategoryChain.INCOMPLETE_FALLBACK_SOURCE.equals(source);
        write(user, true, () -> repository.upsertCategoryApplied(user.getId(), game, binding.getTwitchGameId(),
                binding.getTwitchGameName(), cclSent, custom, incomplete, tw, noGame, Instant.now()));
    }

    /** The stream ended: its state is forgotten. */
    public void clear(UserAccount user) {
        try {
            repository.deleteById(user.getId());
        } catch (RuntimeException e) {
            log.warn("Could not clear the stream state of user {}: {}", user.getId(), e.getMessage());
        } finally {
            reads.remove(user.getId());
        }
    }

    private void write(UserAccount user, boolean requireLive, Runnable upsert) {
        if (requireLive && !streamStateService.isLive(user)) return;
        try {
            upsert.run();
        } catch (RuntimeException e) {
            log.warn("Could not remember the stream state of user {}: {}", user.getId(), e.getMessage());
        } finally {
            reads.remove(user.getId());
        }
    }
}
