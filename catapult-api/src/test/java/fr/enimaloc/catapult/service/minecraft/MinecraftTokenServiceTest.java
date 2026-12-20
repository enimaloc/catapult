package fr.enimaloc.catapult.service.minecraft;

import fr.enimaloc.catapult.domain.minecraft.MinecraftServiceAccount;
import fr.enimaloc.catapult.repository.minecraft.MinecraftServiceAccountRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.xbox.XboxService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MinecraftTokenServiceTest {

    @Mock private MsaAuthClient msaAuthClient;
    @Mock private XboxService xboxService;
    @Mock private MinecraftService minecraftService;
    @Mock private TokenEncryptionService encryption;
    @Mock private MinecraftServiceAccountRepository accountRepository;

    private MinecraftTokenService service;
    private MinecraftServiceAccount account;

    @BeforeEach
    void setup() {
        service = new MinecraftTokenService(msaAuthClient, xboxService, minecraftService,
                encryption, accountRepository, new SimpleMeterRegistry());

        account = new MinecraftServiceAccount();
        account.setId(UUID.randomUUID());
        account.setMinecraftUsername("CatapultBot1");
        account.setMsaRefreshToken("enc-refresh");

        when(encryption.decrypt(anyString())).thenAnswer(inv -> {
            String arg = inv.getArgument(0);
            if ("enc-refresh".equals(arg)) return "refresh-clear";
            if (arg.startsWith("enc:")) return arg.substring(4);
            return arg;
        });
        when(encryption.encrypt(anyString())).thenAnswer(inv -> "enc:" + inv.getArgument(0));
        when(msaAuthClient.refresh("refresh-clear"))
                .thenReturn(new MsaAuthClient.MsaTokens("msa-access", "refresh-new", 3600));

        var xboxToken = new XboxService.Token(Instant.now(), Instant.now().plusSeconds(86400), "xbl", null);
        when(xboxService.getXboxToken("d=msa-access")).thenReturn(xboxToken);
        when(xboxService.getXstsToken(any(XboxService.Token.class))).thenReturn(xboxToken);
        when(minecraftService.getMinecraftToken(any(XboxService.Token.class)))
                .thenReturn(new MinecraftService.Token("user", "mc-token", 86400, null, "Bearer", null));
    }

    @Test
    void getToken_runsFullChainAndReturnsMinecraftToken() {
        assertThat(service.getToken(account)).contains("mc-token");
    }

    @Test
    void getToken_persistsRotatedRefreshTokenEncrypted() {
        service.getToken(account);

        assertThat(account.getMsaRefreshToken()).isEqualTo("enc:refresh-new");
        verify(accountRepository).save(account);
    }

    @Test
    void getToken_secondCallUsesCache() {
        service.getToken(account);
        service.getToken(account);

        verify(msaAuthClient, times(1)).refresh(anyString());
    }

    @Test
    void getToken_chainFailure_returnsEmptyWithoutThrowing() {
        when(msaAuthClient.refresh(anyString())).thenThrow(new RuntimeException("revoked"));

        assertThat(service.getToken(account)).isEmpty();
    }

    @Test
    void evict_forcesRefreshOnNextCall() {
        service.getToken(account);

        var xboxToken = new XboxService.Token(Instant.now(), Instant.now().plusSeconds(86400), "xbl", null);
        when(msaAuthClient.refresh("refresh-new"))
                .thenReturn(new MsaAuthClient.MsaTokens("msa-access-2", "refresh-newer", 3600));
        when(xboxService.getXboxToken(anyString())).thenReturn(xboxToken);

        service.evict(account.getId());
        assertThat(service.getToken(account)).contains("mc-token");

        verify(msaAuthClient, times(2)).refresh(anyString());
    }

    @Test
    void getToken_transientAccountWithoutId_validatesWithoutPersistingOrCaching() {
        // account not persisted yet (enrolment validation): a null id must neither NPE nor write to the database
        var transientAccount = new MinecraftServiceAccount();
        transientAccount.setMinecraftUsername("Nouveau");
        transientAccount.setMsaRefreshToken("enc-refresh");

        assertThat(service.getToken(transientAccount)).contains("mc-token");

        verify(accountRepository, never()).save(any());
    }

    @Test
    void validateChain_returnsRotatedRefreshEncrypted() {
        var chain = service.validateChain("enc-refresh");

        assertThat(chain).isPresent();
        assertThat(chain.get().minecraftToken()).isEqualTo("mc-token");
        assertThat(chain.get().rotatedRefreshTokenEncrypted()).isEqualTo("enc:refresh-new");
        verify(accountRepository, never()).save(any());
    }

    @Test
    void xboxLiveSession_takesTheXboxLiveXsts_andStoresTheRotation() {
        Instant notAfter = Instant.parse("2030-01-01T00:00:00Z");
        var live = new XboxService.Token(Instant.now(), notAfter, "xsts-live",
                new XboxService.DisplayClaims(new XboxService.DisplayClaims.Xui[] {
                    new XboxService.DisplayClaims.Xui("hash", "2535000000000001")}));
        when(accountRepository.findById(account.getId())).thenReturn(Optional.of(account));
        when(xboxService.getXstsToken(eq(XboxService.XBOX_LIVE_RELYING_PARTY), any(XboxService.Token.class)))
                .thenReturn(live);

        var session = service.xboxLiveSession(account.getId());

        assertThat(session).isPresent();
        assertThat(session.get().session().token()).isEqualTo("xsts-live");
        assertThat(session.get().session().userHash()).isEqualTo("hash");
        assertThat(session.get().session().xuid()).isEqualTo("2535000000000001");
        assertThat(session.get().notAfter()).isEqualTo(notAfter);
        assertThat(account.getMsaRefreshToken()).isEqualTo("enc:refresh-new");
        verify(accountRepository).save(account);
        verify(minecraftService, never()).getMinecraftToken(any(XboxService.Token.class));
    }

    @Test
    void xboxLiveSession_failingChain_keepsTheStoredToken() {
        when(accountRepository.findById(account.getId())).thenReturn(Optional.of(account));
        when(xboxService.getXstsToken(eq(XboxService.XBOX_LIVE_RELYING_PARTY), any(XboxService.Token.class)))
                .thenThrow(new IllegalStateException("xsts refused"));

        assertThat(service.xboxLiveSession(account.getId())).isEmpty();
        assertThat(account.getMsaRefreshToken()).isEqualTo("enc-refresh");
        verify(accountRepository, never()).save(any());
    }

    @Test
    void xboxLiveSession_unknownAccount_isEmpty() {
        when(accountRepository.findById(any())).thenReturn(Optional.empty());

        assertThat(service.xboxLiveSession(UUID.randomUUID())).isEmpty();
    }
}
