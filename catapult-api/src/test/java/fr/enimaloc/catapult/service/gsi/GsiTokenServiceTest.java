package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.gsi.GsiToken;
import fr.enimaloc.catapult.repository.gsi.GsiTokenRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GsiTokenServiceTest {

    private final GsiTokenRepository repository = mock(GsiTokenRepository.class);
    private final TokenEncryptionService encryption = new TokenEncryptionService("0123456789abcdef0123456789abcdef");
    private final GsiTokenService service = new GsiTokenService(repository, encryption);
    private final UserAccount user = new UserAccount();
    private final UUID userId = UUID.randomUUID();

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

        verify(repository, org.mockito.Mockito.times(1)).findByTokenHash(anyString());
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
        verify(repository, never()).delete(any());
    }
}
