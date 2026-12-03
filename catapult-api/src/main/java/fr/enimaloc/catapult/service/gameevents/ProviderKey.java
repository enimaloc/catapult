package fr.enimaloc.catapult.service.gameevents;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** Where a game's achievements and stats are read, with its public name (a contract, never renamed). */
public enum ProviderKey {
    STEAM, XBOX, RETROACHIEVEMENTS, BLIZZARD, BUNGIE, RIOT, FACEIT, CHESS, OSU, HYPIXEL, SUPERCELL;

    public String wire() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static Optional<ProviderKey> fromWire(String wire) {
        return Arrays.stream(values()).filter(key -> key.wire().equals(wire)).findFirst();
    }
}
