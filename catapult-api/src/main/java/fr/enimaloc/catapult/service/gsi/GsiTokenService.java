package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.gsi.GsiToken;
import fr.enimaloc.catapult.repository.gsi.GsiTokenRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.account.UserApiTokenService;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.TimeMeter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.time.Clock;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Pattern;

/**
 * A member's Game State Integration token: {@code gsi_} followed by 32 {@link SecureRandom} bytes in base64url
 * without padding. Unlike a personal API token it is kept encrypted, so the member can read it again to paste it
 * into the game's configuration file; the SHA-256 (hex) is what a request is matched by. A game posts every
 * second or so, so the matched member is remembered for {@link #CACHE_TTL}: a replaced token is forgotten as soon
 * as the replacement commits, and a deleted member stays recognised for that long at most. An unknown token is
 * remembered as unknown for as long (at most {@link #MAX_UNKNOWN} of them), unless it is created meanwhile. The
 * memory is per instance, which is enough as a single instance is active at a time (split-brain guard).
 */
@Service
public class GsiTokenService {

    static final Duration CACHE_TTL = Duration.ofSeconds(60);
    private static final String PREFIX = "gsi_";
    private static final int TOKEN_BYTES = 32;
    private static final Pattern FORMAT = Pattern.compile(PREFIX + "[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();
    /** The most unknown token hashes remembered at once. */
    static final int MAX_UNKNOWN = 10_000;
    /** How long a token found valid skips the limit of lookups (see {@link #identify}). */
    static final Duration RECENT_TTL = Duration.ofMinutes(30);
    /** The most token hashes remembered as valid lately at once. */
    static final int MAX_RECENT = 10_000;

    private final GsiTokenRepository repository;
    private final TokenEncryptionService encryption;
    /** The member each known token hash belongs to; only hashes the database has matched are added. */
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();
    /** When each unknown token hash was last looked up: a game left with an old token posts it every second. */
    private final Map<String, Instant> unknown = new ConcurrentHashMap<>();
    /**
     * The token hashes found valid in the last {@link #RECENT_TTL}: looked up again past {@link #CACHE_TTL}, but
     * never held back by the limit of lookups. Forgotten with the token like {@link #cache}.
     */
    private final Map<String, Cached> recent = new ConcurrentHashMap<>();
    /** One lock per member creating their first token (see {@link #currentOrCreate}). */
    private final Map<UUID, Object> creating = new ConcurrentHashMap<>();
    /** How many token changes have committed: a lookup remembers its answer only when none did meanwhile. */
    private final AtomicLong generation = new AtomicLong();
    /** The database lookups of tokens not remembered, for all members together. */
    private final Bucket lookups;

    private record Cached(UUID userId, Instant cachedAt) {}

    /** Who a token names: a member, nobody, or not known yet (its lookup refused for now). */
    public record Authentication(UUID userId, boolean limited) {
        public static final Authentication UNKNOWN = new Authentication(null, false);
        /** Over {@code unknown-lookups-per-second}: not looked up, so neither a member nor a stranger. */
        public static final Authentication LIMITED = new Authentication(null, true);

        public static Authentication of(UUID userId) {
            return new Authentication(userId, false);
        }

        public Optional<UUID> member() {
            return Optional.ofNullable(userId);
        }
    }

    @Autowired
    public GsiTokenService(GsiTokenRepository repository, TokenEncryptionService encryption,
                           GsiProperties properties, ApplicationEventPublisher events) {
        this(repository, encryption, properties, events, Clock.systemUTC());
    }

    GsiTokenService(GsiTokenRepository repository, TokenEncryptionService encryption, GsiProperties properties,
                    ApplicationEventPublisher events, Clock clock) {
        this.repository = repository;
        this.encryption = encryption;
        this.clock = clock;
        this.events = events;
        int perSecond = Math.max(1, properties.getUnknownLookupsPerSecond());
        this.lookups = Bucket.builder()
                .addLimit(Bandwidth.builder().capacity(perSecond)
                        .refillGreedy(perSecond, Duration.ofSeconds(1)).build())
                .withCustomTimePrecision(new TimeMeter() {
                    @Override
                    public long currentTimeNanos() {
                        Instant now = clock.instant();
                        return now.getEpochSecond() * 1_000_000_000L + now.getNano();
                    }

                    @Override
                    public boolean isWallClockBased() {
                        return true;
                    }
                })
                .build();
    }

    /** A new token for {@code user}, replacing theirs if any: the old one stops working at once. */
    @Transactional
    public String regenerate(UserAccount user) {
        byte[] raw = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(raw);
        String token = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        store(user, token);
        return token;
    }

    /** Makes {@code token} {@code user}'s, replacing theirs if any. */
    void store(UserAccount user, String token) {
        Optional<GsiToken> previous = repository.findById(user.getId());
        // Read before the entity is updated in place
        Optional<String> oldHash = previous.map(GsiToken::getTokenHash);
        GsiToken stored = previous.orElseGet(() -> new GsiToken(user.getId(), null, null, null));
        stored.setTokenEncrypted(encryption.encrypt(token));
        stored.setTokenHash(hash(token));
        // Microseconds: what the database keeps
        stored.setCreatedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        repository.save(stored);
        oldHash.ifPresent(this::evictAfterCommit);
        events.publishEvent(new GsiTokenChangedEvent(user.getId()));
        // a new token is known at once, and again after the commit (a lookup in between remembered it unknown)
        String newHash = hash(token);
        unknown.remove(newHash);
        forgetUnknownAfterCommit(newHash);
    }

    /**
     * {@code user}'s token, created when they have none. Two first downloads at once must not both create one: they
     * are taken one at a time here, and the insert losing to another instance's serves the token that one created.
     * Not transactional: each step commits on its own, so the losing insert fails here, where it is caught.
     */
    public String currentOrCreate(UserAccount user) {
        synchronized (creating.computeIfAbsent(user.getId(), id -> new Object())) {
            Optional<String> current = current(user);
            if (current.isPresent()) return current.get();
            try {
                return regenerate(user);
            } catch (DataIntegrityViolationException e) {
                return current(user).orElseThrow(() -> e);
            }
        }
    }

    /** {@code user}'s token, decrypted; empty when they have none. */
    @Transactional(readOnly = true)
    public Optional<String> current(UserAccount user) {
        return repository.findById(user.getId())
                .map(stored -> encryption.decrypt(stored.getTokenEncrypted()));
    }

    /** The member {@code token} belongs to; empty for anything that is not a current token, or not looked up. */
    public Optional<UUID> authenticate(String token) {
        return identify(token).member();
    }

    /**
     * Who {@code token} names. No transaction: a remembered token reads no database, and a lookup has its own.
     * Over {@code unknown-lookups-per-second}, a token neither remembered nor valid in the last {@link #RECENT_TTL}
     * is not looked up ({@link Authentication#LIMITED}) and not remembered unknown: a flood of fake tokens holds
     * back new tokens only, never a member whose token worked lately (still looked up, so a revoked one is refused).
     */
    public Authentication identify(String token) {
        if (token == null || !FORMAT.matcher(token).matches()) return Authentication.UNKNOWN;
        String hash = hash(token);
        Cached cached = cache.get(hash);
        Instant now = clock.instant();
        if (cached != null && now.isBefore(cached.cachedAt().plus(CACHE_TTL))) {
            return Authentication.of(cached.userId());
        }
        Instant missed = unknown.get(hash);
        if (missed != null && now.isBefore(missed.plus(CACHE_TTL))) return Authentication.UNKNOWN;
        Cached lately = recent.get(hash);
        boolean validLately = lately != null && now.isBefore(lately.cachedAt().plus(RECENT_TTL));
        if (!validLately && !lookups.tryConsume(1)) return Authentication.LIMITED;
        // A token replaced or created while it is looked up: the answer read may be stale already
        long seen = generation.get();
        Optional<UUID> found = repository.findByTokenHash(hash).map(GsiToken::getUserId);
        if (found.isPresent()) {
            cache.put(hash, new Cached(found.get(), now));
            rememberRecent(hash, new Cached(found.get(), now));
            unknown.remove(hash);
            if (generation.get() != seen) {
                cache.remove(hash);
                recent.remove(hash);
            }
        } else {
            cache.remove(hash);
            recent.remove(hash);
            rememberUnknown(hash, now);
            if (generation.get() != seen) unknown.remove(hash);
        }
        return Authentication.of(found.orElse(null));
    }

    /** Remembers {@code hash} as valid lately; when full, the expired entries go first, then all of them. */
    private void rememberRecent(String hash, Cached valid) {
        if (recent.size() >= MAX_RECENT && !recent.containsKey(hash)) {
            recent.values().removeIf(at -> !valid.cachedAt().isBefore(at.cachedAt().plus(RECENT_TTL)));
            if (recent.size() >= MAX_RECENT) recent.clear();
        }
        recent.put(hash, valid);
    }

    /** Remembers {@code hash} as unknown; when full, the expired entries go first, then all of them. */
    private void rememberUnknown(String hash, Instant now) {
        if (unknown.size() >= MAX_UNKNOWN) {
            unknown.values().removeIf(at -> !now.isBefore(at.plus(CACHE_TTL)));
            if (unknown.size() >= MAX_UNKNOWN) unknown.clear();
        }
        unknown.put(hash, now);
    }

    /** Forgets {@code hash} once the transaction replacing it has committed, so a concurrent lookup cannot revive it. */
    private void evictAfterCommit(String hash) {
        afterCommit(() -> {
            cache.remove(hash);
            recent.remove(hash);
        });
    }

    private void forgetUnknownAfterCommit(String hash) {
        afterCommit(() -> unknown.remove(hash));
    }

    /**
     * Runs {@code forget} once the change commits (at once without a transaction), counted first in
     * {@link #generation}: a lookup that started before then does not remember its answer.
     */
    private void afterCommit(Runnable forget) {
        Runnable counted = () -> {
            generation.incrementAndGet();
            forget.run();
        };
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            counted.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                counted.run();
            }
        });
    }

    /** How many unknown token hashes are remembered now. */
    int unknownRemembered() {
        return unknown.size();
    }

    public static String hash(String token) {
        return UserApiTokenService.hash(token);
    }
}
