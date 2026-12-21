package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;

import java.util.List;

/**
 * Reads a member's Xbox presence over REST the way a variant would ({@code userpresence}, or {@code peoplehub} for
 * {@link XboxPresenceVariant#PEOPLEHUB}), for an observation: nothing it reads is stored in the member's realtime
 * state.
 */
public interface XboxPresenceReader {

    /** What a read gave: the active titles, or why there are none to tell. */
    sealed interface Read {
        record Titles(List<XboxActiveTitle> titles) implements Read {}
        /** A 503, or any other failure: this pass tells nothing. */
        record Unavailable() implements Read {}
        /** A 429: the observation's calls must stop before they cost the member's own. */
        record RateLimited() implements Read {}
        /** A 401 or 403: the provider refuses the member's session for this read. */
        record Refused() implements Read {}
    }

    Read read(UserAccount user, XboxUserTokenService.XstsSession session, XboxPresenceVariant variant);
}
