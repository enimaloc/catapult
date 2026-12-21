package fr.enimaloc.catapult.service.xbox;

import java.util.UUID;

/** Hears where a member's Xbox presence was read from on each detection: {@code rest}, {@code rta-cache}... */
@FunctionalInterface
public interface XboxPresenceSourceListener {

    void onSource(UUID userId, String source);
}
