package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.gsi.GsiToken;
import fr.enimaloc.catapult.repository.gsi.GsiTokenRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GsiTokenServiceTest {

    private final GsiTokenRepository repository = mock(GsiTokenRepository.class);
    private final TokenEncryptionService encryption = new TokenEncryptionService("0123456789abcdef0123456789abcdef");
    private final java.util.concurrent.atomic.AtomicReference<Instant> now =
            new java.util.concurrent.atomic.AtomicReference<>(Instant.parse("2026-12-07T10:00:00Z"));
    private final Clock clock = new Clock() {
        public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId zone) { return this; }
        public Instant instant() { return now.get(); }
    };
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final GsiTokenService service = service(1_000_000);
    private final UserAccount user = new UserAccount();
    private final UUID userId = UUID.randomUUID();

    private GsiTokenService service(int unknownLookupsPerSecond) {
        GsiProperties properties = new GsiProperties();
        properties.setUnknownLookupsPerSecond(unknownLookupsPerSecond);
        return new GsiTokenService(repository, encryption, properties, events, clock);
    }

    @BeforeEach
    void setUp() {
        user.setId(userId);
        when(repository.findById(userId)).thenReturn(Optional.empty());
    }

    private GsiToken stored(String token) {
        return new GsiToken(userId, encryption.encrypt(token), GsiTokenService.hash(token), null);
    }

    @Test
    void regenerateReturnsAPrefixedToken() {
        assertThat(service.regenerate(user)).matches("^gsi_[A-Za-z0-9_-]{43}$");
    }

    @Test
    void currentDecryptsTheStoredToken() {
        String token = service.regenerate(user);
        ArgumentCaptor<GsiToken> saved = ArgumentCaptor.forClass(GsiToken.class);
        verify(repository).save(saved.capture());
        when(repository.findById(userId)).thenReturn(Optional.of(saved.getValue()));

        assertThat(service.current(user)).contains(token);
    }

    @Test
    void currentIsEmptyWithoutAToken() {
        assertThat(service.current(user)).isEmpty();
    }

    @Test
    void authenticateFindsTheUserByHash() {
        String token = "gsi_" + "A".repeat(43);
        when(repository.findByTokenHash(GsiTokenService.hash(token))).thenReturn(Optional.of(stored(token)));

        assertThat(service.authenticate(token)).contains(userId);
    }

    @Test
    void authenticateRejectsAnUnknownToken() {
        String token = "gsi_" + "B".repeat(43);
        when(repository.findByTokenHash(anyString())).thenReturn(Optional.empty());

        assertThat(service.authenticate(token)).isEmpty();
    }

    @Test
    void authenticateRejectsAMalformedToken() {
        assertThat(service.authenticate("cat_" + "A".repeat(43))).isEmpty();
        assertThat(service.authenticate("gsi_short")).isEmpty();
        assertThat(service.authenticate(null)).isEmpty();
        verifyNoInteractions(repository);
    }

    @Test
    void authenticateServesARepeatFromTheCache() {
        String token = "gsi_" + "C".repeat(43);
        when(repository.findByTokenHash(GsiTokenService.hash(token))).thenReturn(Optional.of(stored(token)));

        service.authenticate(token);
        service.authenticate(token);

        verify(repository, times(1)).findByTokenHash(anyString());
    }

    @Test
    void regenerateInvalidatesTheOldToken() {
        String old = "gsi_" + "D".repeat(43);
        String oldHash = GsiTokenService.hash(old);
        GsiToken previous = stored(old);
        when(repository.findByTokenHash(oldHash)).thenReturn(Optional.of(previous));
        when(repository.findById(userId)).thenReturn(Optional.of(previous));
        assertThat(service.authenticate(old)).contains(userId);

        service.regenerate(user);
        when(repository.findByTokenHash(oldHash)).thenReturn(Optional.empty());

        assertThat(service.authenticate(old)).isEmpty();
    }

    @Test
    void aCachedHitOlderThanTheTtlGoesBackToTheRepository() {
        String token = "gsi_" + "E".repeat(43);
        when(repository.findByTokenHash(GsiTokenService.hash(token))).thenReturn(Optional.of(stored(token)));

        service.authenticate(token);
        now.set(now.get().plusSeconds(30));
        service.authenticate(token);
        verify(repository, times(1)).findByTokenHash(anyString());

        now.set(now.get().plusSeconds(31));
        service.authenticate(token);
        verify(repository, times(2)).findByTokenHash(anyString());
    }

    @Test
    void anUnknownTokenIsRememberedForTheTtl() {
        String token = "gsi_" + "F".repeat(43);
        when(repository.findByTokenHash(anyString())).thenReturn(Optional.empty());

        assertThat(service.authenticate(token)).isEmpty();
        now.set(now.get().plusSeconds(59));
        assertThat(service.authenticate(token)).isEmpty();
        verify(repository, times(1)).findByTokenHash(anyString());

        now.set(now.get().plusSeconds(2));
        assertThat(service.authenticate(token)).isEmpty();
        verify(repository, times(2)).findByTokenHash(anyString());
    }

    @Test
    void aCreatedTokenIsAcceptedAtOnceEvenIfItWasRememberedUnknown() {
        String token = "gsi_" + "G".repeat(43);
        when(repository.findByTokenHash(anyString())).thenReturn(Optional.empty());
        assertThat(service.authenticate(token)).isEmpty();

        service.store(user, token);
        when(repository.findByTokenHash(GsiTokenService.hash(token))).thenReturn(Optional.of(stored(token)));

        assertThat(service.authenticate(token)).contains(userId);
    }

    @Test
    void theUnknownTokensRememberedAreBounded() {
        when(repository.findByTokenHash(anyString())).thenReturn(Optional.empty());
        for (int i = 0; i < GsiTokenService.MAX_UNKNOWN + 5; i++) {
            service.authenticate("gsi_" + String.format("%043d", i));
        }

        assertThat(service.unknownRemembered()).isLessThanOrEqualTo(GsiTokenService.MAX_UNKNOWN);
    }

    /** A payload every second must not hold a database connection: only a lookup does, in its own transaction. */
    @Test
    void authenticateNeedsNoTransaction() throws NoSuchMethodException {
        assertThat(GsiTokenService.class.getMethod("authenticate", String.class)
                .isAnnotationPresent(org.springframework.transaction.annotation.Transactional.class)).isFalse();
    }

    @Test
    void theDatabaseLookupsOfUnknownTokensAreLimitedForAll() {
        GsiTokenService limited = service(3);
        when(repository.findByTokenHash(anyString())).thenReturn(Optional.empty());

        for (int i = 0; i < 4; i++) {
            assertThat(limited.authenticate("gsi_" + String.format("%043d", i))).isEmpty();
        }
        verify(repository, times(3)).findByTokenHash(anyString());

        now.set(now.get().plusSeconds(1));
        limited.authenticate("gsi_" + String.format("%043d", 4));
        verify(repository, times(4)).findByTokenHash(anyString());
    }

    @Test
    void aCachedTokenIsAcceptedWhileTheLookupsAreExhausted() {
        GsiTokenService limited = service(1);
        String token = "gsi_" + "H".repeat(43);
        when(repository.findByTokenHash(GsiTokenService.hash(token))).thenReturn(Optional.of(stored(token)));
        assertThat(limited.authenticate(token)).contains(userId);

        assertThat(limited.authenticate("gsi_" + "I".repeat(43))).isEmpty();
        assertThat(limited.authenticate(token)).contains(userId);
    }

    /** A lookup that read the token just before it was replaced must not remember it after the replacement. */
    @Test
    void aTokenReplacedDuringItsLookupIsNotRemembered() {
        String old = "gsi_" + "J".repeat(43);
        String oldHash = GsiTokenService.hash(old);
        GsiToken previous = stored(old);
        when(repository.findById(userId)).thenReturn(Optional.of(previous));
        when(repository.findByTokenHash(oldHash)).thenAnswer(invocation -> {
            // read, then replaced and committed before the lookup's answer is remembered
            GsiToken read = new GsiToken(userId, previous.getTokenEncrypted(), oldHash, null);
            service.regenerate(user);
            return Optional.of(read);
        });

        assertThat(service.authenticate(old)).contains(userId);
        doReturn(Optional.empty()).when(repository).findByTokenHash(oldHash);

        assertThat(service.authenticate(old)).isEmpty();
    }

    /** Likewise, a lookup that missed a token created meanwhile must not remember it unknown. */
    @Test
    void aTokenCreatedDuringItsLookupIsNotRememberedUnknown() {
        String token = "gsi_" + "K".repeat(43);
        String hash = GsiTokenService.hash(token);
        when(repository.findByTokenHash(hash)).thenAnswer(invocation -> {
            service.store(user, token);
            return Optional.empty();
        });

        assertThat(service.authenticate(token)).isEmpty();
        doReturn(Optional.of(stored(token))).when(repository).findByTokenHash(hash);

        assertThat(service.authenticate(token)).contains(userId);
    }

    /** Fake tokens use up the lookups: a member whose token was valid lately is still looked up and let in. */
    @Test
    void aKnownMemberIsNotLockedOutByAFakeTokenFlood() {
        GsiTokenService limited = service(2);
        String token = "gsi_" + "L".repeat(43);
        when(repository.findByTokenHash(anyString())).thenReturn(Optional.empty());
        when(repository.findByTokenHash(GsiTokenService.hash(token))).thenReturn(Optional.of(stored(token)));
        assertThat(limited.authenticate(token)).contains(userId);

        // the member's remembered answer expires during a flood of fake tokens
        now.set(now.get().plus(GsiTokenService.CACHE_TTL).plusSeconds(1));
        for (int i = 0; i < 5; i++) {
            limited.authenticate("gsi_" + String.format("%043d", i));
        }

        assertThat(limited.identify(token).member()).contains(userId);
        verify(repository, times(2)).findByTokenHash(GsiTokenService.hash(token));
    }

    /** A token valid lately is looked up still: revoked meanwhile, it is refused at once. */
    @Test
    void aTokenValidLatelyIsStillCheckedAgainstTheDatabase() {
        GsiTokenService limited = service(1);
        String token = "gsi_" + "M".repeat(43);
        when(repository.findByTokenHash(GsiTokenService.hash(token))).thenReturn(Optional.of(stored(token)));
        assertThat(limited.authenticate(token)).contains(userId);

        now.set(now.get().plus(GsiTokenService.CACHE_TTL).plusSeconds(1));
        when(repository.findByTokenHash(anyString())).thenReturn(Optional.empty());
        limited.authenticate("gsi_" + "N".repeat(43));

        assertThat(limited.identify(token)).isEqualTo(GsiTokenService.Authentication.UNKNOWN);
    }

    @Test
    void aRefusedLookupIsNotRememberedAsUnknown() {
        GsiTokenService limited = service(1);
        String token = "gsi_" + "O".repeat(43);
        when(repository.findByTokenHash(anyString())).thenReturn(Optional.empty());
        limited.authenticate("gsi_" + "P".repeat(43));

        assertThat(limited.identify(token)).isEqualTo(GsiTokenService.Authentication.LIMITED);
        assertThat(limited.unknownRemembered()).isEqualTo(1);

        now.set(now.get().plusSeconds(1));
        when(repository.findByTokenHash(GsiTokenService.hash(token))).thenReturn(Optional.of(stored(token)));
        assertThat(limited.identify(token).member()).contains(userId);
    }

    @Test
    void currentOrCreateKeepsTheCurrentToken() {
        String token = "gsi_" + "Q".repeat(43);
        when(repository.findById(userId)).thenReturn(Optional.of(stored(token)));

        assertThat(service.currentOrCreate(user)).isEqualTo(token);
        verify(repository, never()).save(any());
    }

    /** Two first downloads at once: the one losing the insert serves the token the other created. */
    @Test
    void currentOrCreateServesTheTokenAConcurrentDownloadCreated() {
        String theirs = "gsi_" + "R".repeat(43);
        when(repository.findById(userId)).thenReturn(Optional.empty(), Optional.empty(),
                Optional.of(stored(theirs)));
        when(repository.save(any())).thenThrow(new DataIntegrityViolationException("duplicate key"));

        assertThat(service.currentOrCreate(user)).isEqualTo(theirs);
    }

    @Test
    void regenerateTellsTheTokenChanged() {
        service.regenerate(user);

        verify(events).publishEvent(new GsiTokenChangedEvent(userId));
    }
}
