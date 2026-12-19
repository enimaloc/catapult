package fr.enimaloc.catapult.service.xbox;

import fr.enimaloc.catapult.domain.account.UserAccount;

/**
 * Whose Xbox link serves an account: its own, except in the simulation, where a fictitious account may borrow another
 * account's link to read a real Xbox presence. Only the token comes from the holder: the presence state, the
 * experiment's variant and the debug log stay the account's own.
 */
@FunctionalInterface
public interface XboxLinkHolder {

    /** Every account holds its own link. */
    XboxLinkHolder SELF = account -> account;

    /** The account whose Xbox token serves {@code account}; {@code account} itself when it borrows none. */
    UserAccount holderOf(UserAccount account);
}
