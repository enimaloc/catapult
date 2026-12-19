package fr.enimaloc.catapult.service.gameevents;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/**
 * Where a game's achievements and stats are read, with its public name (a contract, never renamed). {@link #GSI} is
 * the game itself sending its state while it is played: no reader polls it and it is never one of a game's sources.
 */
public enum ProviderKey {
    STEAM, XBOX, RETROACHIEVEMENTS, BLIZZARD, BUNGIE, RIOT, FACEIT, CHESS, OSU, HYPIXEL, SUPERCELL, GSI;

    /** Whether a reader polls it: every provider but {@link #GSI}, which pushes its events. */
    public boolean polled() {
        return this != GSI;
    }

    public String wire() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<ProviderKey> fromWire(String wire) {
        return Arrays.stream(values()).filter(key -> key.wire().equals(wire)).findFirst();
    }
}
