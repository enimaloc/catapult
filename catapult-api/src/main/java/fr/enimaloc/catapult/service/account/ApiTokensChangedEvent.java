package fr.enimaloc.catapult.service.account;

import java.util.UUID;

/**
 * One of the member's personal API tokens was revoked or replaced: what was opened with it and is still open (a
 * stream) must end, so that reopening it checks the tokens they have now.
 */
public record ApiTokensChangedEvent(UUID userId) {
}
