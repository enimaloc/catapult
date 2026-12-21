package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.xbox.XboxLinkHolder;
import fr.enimaloc.catapult.simulation.SimulationRegistry;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;

/**
 * In the simulation, a fictitious account set to borrow another account's Xbox link ({@link SimulationRegistry#borrowedXbox})
 * is served by that account's token. A source that is gone leaves the account on its own (which has no link).
 */
@Component
@ConditionalOnBooleanProperty("catapult.simulation.enabled")
public class SimulatedXboxLinkHolder implements XboxLinkHolder {

    private final SimulationRegistry registry;
    private final UserAccountRepository accounts;

    public SimulatedXboxLinkHolder(SimulationRegistry registry, UserAccountRepository accounts) {
        this.registry = registry;
        this.accounts = accounts;
    }

    @Override
    public UserAccount holderOf(UserAccount account) {
        if (account.getId() == null) {
            return account;
        }
        return registry.borrowedXbox(account.getId())
            .flatMap(accounts::findById)
            .orElse(account);
    }
}
