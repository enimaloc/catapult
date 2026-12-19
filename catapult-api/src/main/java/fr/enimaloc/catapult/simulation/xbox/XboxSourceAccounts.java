package fr.enimaloc.catapult.simulation.xbox;

import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import fr.enimaloc.catapult.simulation.account.FictitiousAccountService;
import fr.enimaloc.catapult.simulation.account.FictitiousIdentity;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The fictitious account that holds an Xbox link copied in by hand (a member's, with their consent), for other
 * fictitious accounts to borrow. Its bot is off and it has no binding: it is never detected nor given a socket
 * itself, it only lends its token. The refresh token is stored encrypted and never logged nor returned.
 */
@Slf4j
@Service
@Profile("mock")
@ConditionalOnBooleanProperty("catapult.simulation.enabled")
@DependsOn("mockGuard")
public class XboxSourceAccounts {

    /** The source account's username. */
    public static final String SOURCE_USERNAME = "xbox-source";

    private final FictitiousAccountService accounts;
    private final OAuthTokenRepository tokens;
    private final TokenEncryptionService encryption;
    private final ObjectProvider<XboxUserTokenService> tokenService;

    public XboxSourceAccounts(FictitiousAccountService accounts, OAuthTokenRepository tokens,
                              TokenEncryptionService encryption, ObjectProvider<XboxUserTokenService> tokenService) {
        this.accounts = accounts;
        this.tokens = tokens;
        this.encryption = encryption;
        this.tokenService = tokenService;
    }

    /**
     * Stores {@code refreshToken} (a Microsoft refresh token of the Xbox app the back runs with) as the source
     * account's Xbox link, creating that account the first time.
     *
     * @return the source account's id
     * @throws IllegalArgumentException for a blank token
     */
    @Transactional
    public UUID importSource(String refreshToken) {
        if (refreshToken == null || refreshToken.isBlank()) {
            throw new IllegalArgumentException("The refresh token is empty");
        }
        UserAccount source = accounts.list().stream()
            .filter(account -> SOURCE_USERNAME.equals(account.getTwitchUsername()))
            .findFirst()
            .orElseGet(() -> accounts.create(FictitiousIdentity.named(SOURCE_USERNAME), false, List.of(), false));
        OAuthToken token = tokens.findByUserAndProvider(source, OAuthToken.Provider.XBOX).orElseGet(OAuthToken::new);
        token.setUser(source);
        token.setProvider(OAuthToken.Provider.XBOX);
        token.setRefreshToken(encryption.encrypt(refreshToken.trim()));
        // Expired on purpose: the first use refreshes it from the refresh token
        token.setAccessToken(encryption.encrypt("imported"));
        token.setExpiresAt(Instant.EPOCH);
        tokens.save(token);
        tokenService.ifAvailable(service -> service.evict(source.getId()));
        log.info("Xbox link imported into the source account {}", source.getId());
        return source.getId();
    }
}
