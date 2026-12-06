package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.gsi.GsiToken;
import fr.enimaloc.catapult.repository.gsi.GsiTokenRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.account.UserApiTokenService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
 * second or so, so the matched member is remembered until the token is replaced.
 */
@Service
@RequiredArgsConstructor
public class GsiTokenService {

    private static final String PREFIX = "gsi_";
    private static final int TOKEN_BYTES = 32;
    private static final Pattern FORMAT = Pattern.compile(PREFIX + "[A-Za-z0-9_-]{43}");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final GsiTokenRepository repository;
    private final TokenEncryptionService encryption;
    /** The member each known token hash belongs to; only hashes the database has matched are added. */
    private final Map<String, UUID> cache = new ConcurrentHashMap<>();

    /** A new token for {@code user}, replacing theirs if any: the old one stops working at once. */
    @Transactional
    public String regenerate(UserAccount user) {
        byte[] raw = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(raw);
        String token = PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        Optional<GsiToken> previous = repository.findById(user.getId());
        GsiToken stored = previous.orElseGet(() -> new GsiToken(user.getId(), null, null, null));
        previous.map(GsiToken::getTokenHash).ifPresent(cache::remove);
        stored.setTokenEncrypted(encryption.encrypt(token));
        stored.setTokenHash(hash(token));
        // Microseconds: what the database keeps
        stored.setCreatedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        repository.save(stored);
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
        UUID cached = cache.get(hash);
        if (cached != null) return Optional.of(cached);
        Optional<UUID> found = repository.findByTokenHash(hash).map(GsiToken::getUserId);
        found.ifPresent(userId -> cache.put(hash, userId));
        return found;
    }

    public static String hash(String token) {
        return UserApiTokenService.hash(token);
    }
}
