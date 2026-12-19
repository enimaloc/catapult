package fr.enimaloc.catapult.simulation.xbox;

import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import fr.enimaloc.catapult.simulation.account.FictitiousAccountService;
import fr.enimaloc.catapult.simulation.account.FictitiousIdentity;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class XboxSourceAccountsTest {

    private final FictitiousAccountService accounts = mock(FictitiousAccountService.class);
    private final OAuthTokenRepository tokens = mock(OAuthTokenRepository.class);
    private final TokenEncryptionService encryption = new TokenEncryptionService("0123456789abcdef0123456789abcdef");
    private final XboxUserTokenService tokenService = mock(XboxUserTokenService.class);
    private final XboxSourceAccounts sources;

    XboxSourceAccountsTest() {
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("xboxUserTokenService", tokenService);
        sources = new XboxSourceAccounts(accounts, tokens, encryption, beans.getBeanProvider(XboxUserTokenService.class));
    }

    private static UserAccount account(String username) {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        account.setTwitchId("m1");
        account.setTwitchUsername(username);
        return account;
    }

    @Test
    void importCreatesTheSourceWithoutBot_andStoresTheTokenEncrypted() {
        UserAccount source = account(XboxSourceAccounts.SOURCE_USERNAME);
        when(accounts.list()).thenReturn(List.of());
        when(accounts.create(any(FictitiousIdentity.class), anyBoolean(), anyList(), anyBoolean())).thenReturn(source);
        when(tokens.findByUserAndProvider(source, OAuthToken.Provider.XBOX)).thenReturn(Optional.empty());

        UUID id = sources.importSource("  M.C123-refresh  ");

        assertThat(id).isEqualTo(source.getId());
        verify(accounts).create(any(FictitiousIdentity.class), org.mockito.ArgumentMatchers.eq(false), anyList(),
            org.mockito.ArgumentMatchers.eq(false));
        ArgumentCaptor<OAuthToken> saved = ArgumentCaptor.forClass(OAuthToken.class);
        verify(tokens).save(saved.capture());
        assertThat(saved.getValue().getProvider()).isEqualTo(OAuthToken.Provider.XBOX);
        assertThat(saved.getValue().getUser()).isSameAs(source);
        assertThat(saved.getValue().getRefreshToken()).isNotEqualTo("M.C123-refresh");
        assertThat(encryption.decrypt(saved.getValue().getRefreshToken())).isEqualTo("M.C123-refresh");
        verify(tokenService).evict(source.getId());
    }

    @Test
    void reimportUpdatesTheSameSource() {
        UserAccount source = account(XboxSourceAccounts.SOURCE_USERNAME);
        OAuthToken existing = new OAuthToken();
        when(accounts.list()).thenReturn(List.of(account("alice"), source));
        when(tokens.findByUserAndProvider(source, OAuthToken.Provider.XBOX)).thenReturn(Optional.of(existing));

        assertThat(sources.importSource("new")).isEqualTo(source.getId());

        verify(accounts, never()).create(any(), anyBoolean(), anyList(), anyBoolean());
        verify(tokens).save(existing);
        assertThat(encryption.decrypt(existing.getRefreshToken())).isEqualTo("new");
    }

    @Test
    void aBlankTokenIsRefused() {
        assertThatThrownBy(() -> sources.importSource(" ")).isInstanceOf(IllegalArgumentException.class);
    }
}
