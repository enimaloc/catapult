package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.simulation.SimulationRegistry;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SimulatedXboxLinkHolderTest {

    private final SimulationRegistry registry = mock(SimulationRegistry.class);
    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final SimulatedXboxLinkHolder holder = new SimulatedXboxLinkHolder(registry, accounts);

    private static UserAccount account() {
        UserAccount account = new UserAccount();
        account.setId(UUID.randomUUID());
        return account;
    }

    @Test
    void aBorrowerIsServedByItsSource() {
        UserAccount borrower = account();
        UserAccount source = account();
        when(registry.borrowedXbox(borrower.getId())).thenReturn(Optional.of(source.getId()));
        when(accounts.findById(source.getId())).thenReturn(Optional.of(source));

        assertThat(holder.holderOf(borrower)).isSameAs(source);
    }

    @Test
    void anAccountThatBorrowsNothingHoldsItsOwnLink() {
        UserAccount account = account();
        when(registry.borrowedXbox(account.getId())).thenReturn(Optional.empty());

        assertThat(holder.holderOf(account)).isSameAs(account);
    }

    @Test
    void aSourceGoneLeavesTheAccountOnItsOwn() {
        UserAccount borrower = account();
        when(registry.borrowedXbox(borrower.getId())).thenReturn(Optional.of(UUID.randomUUID()));

        assertThat(holder.holderOf(borrower)).isSameAs(borrower);
    }
}
