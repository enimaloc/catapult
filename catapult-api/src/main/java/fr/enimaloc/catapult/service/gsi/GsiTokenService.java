package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.gsi.GsiToken;
import fr.enimaloc.catapult.repository.gsi.GsiTokenRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.account.UserApiTokenService;
import org.springframework.beans.factory.annotation.Autowired;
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
import java.util.regex.Pattern;

/**
 * A member's Game State Integration token: {@code gsi_} followed by 32 {@link SecureRandom} bytes in base64url
 * without padding. Unlike a personal API token it is kept encrypted, so the member can read it again to paste it
 * into the game's configuration file; the SHA-256 (hex) is what a request is matched by. A game posts every
 * second or so, so the matched member is remembered for {@link #CACHE_TTL}: a replaced token is forgotten as soon
 * as the replacement commits, and a deleted member stays recognised for that long at most. The memory is per
 * instance, which is enough as a single instance is active at a time (split-brain guard).
 */
@Service
public class GsiTokenService {

    static final Duration CACHE_TTL = Duration.ofSeconds(60);
    private static final String PREFIX = "gsi_";
    private static final int TOKEN_BYTES = 32;
    private static final Pattern FORMAT = Pattern.compile(PREFIX + "[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GsiTokenRepository repository;
    private final TokenEncryptionService encryption;
    /** The member each known token hash belongs to; only hashes the database has matched are added. */
    private final Clock clock;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    private record Cached(UUID userId, Instant cachedAt) {}

    @Autowired
    public GsiTokenService(GsiTokenRepository repository, TokenEncryptionService encryption) {
        this(repository, encryption, Clock.systemUTC());
    }

    GsiTokenService(GsiTokenRepository repository, TokenEncryptionService encryption, Clock clock) {
        this.repository = repository;
        this.encryption = encryption;
        this.clock = clock;
    }

    /** A new token for {@code user}, replacing theirs if any: the old one stops working at once. */
    @Transactional
    public String regenerate(UserAccount user) {
        byte[] raw = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(raw);
        String token = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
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
        return token;
    }

    /** {@code user}'s token, decrypted; empty when they have none. */
    @Transactional(readOnly = true)
    public Optional<String> current(UserAccount user) {
        return repository.findById(user.getId())
                .map(stored -> encryption.decrypt(stored.getTokenEncrypted()));
    }

    /** The member {@code token} belongs to; empty for anything that is not a current token. */
    @Transactional(readOnly = true)
    public Optional<UUID> authenticate(String token) {
        if (token == null || !FORMAT.matcher(token).matches()) return Optional.empty();
        String hash = hash(token);
        Cached cached = cache.get(hash);
        Instant now = clock.instant();
        if (cached != null && now.isBefore(cached.cachedAt().plus(CACHE_TTL))) return Optional.of(cached.userId());
        Optional<UUID> found = repository.findByTokenHash(hash).map(GsiToken::getUserId);
        if (found.isPresent()) cache.put(hash, new Cached(found.get(), now));
        else cache.remove(hash);
        return found;
    }

    /** Forgets {@code hash} once the transaction replacing it has committed, so a concurrent lookup cannot revive it. */
    private void evictAfterCommit(String hash) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            cache.remove(hash);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                cache.remove(hash);
            }
        });
    }

    public static String hash(String token) {
        return UserApiTokenService.hash(token);
    }
}
