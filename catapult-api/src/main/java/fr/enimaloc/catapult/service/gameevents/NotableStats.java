package fr.enimaloc.catapult.service.gameevents;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The stats Catapult follows on its own for each provider (a {@code stats.changed} at each change), with their
 * names as shown and whether they are numbers (a threshold applies only to a number).
 */
public final class NotableStats {

    /** One stat a provider shows: its stable key, its name and whether a threshold can apply. */
    public record Stat(String key, String name, boolean numeric) {
    }

    private static final List<String> CHESSCOM = List.of("bullet", "blitz", "rapid", "daily");
    private static final List<String> LICHESS = List.of("bullet", "blitz", "rapid", "classical", "correspondence");

    private static final Map<ProviderKey, List<Stat>> BY_PROVIDER = build();

    private NotableStats() {
    }

    public static List<Stat> of(ProviderKey provider) {
        return BY_PROVIDER.getOrDefault(provider, List.of());
    }

    public static Optional<Stat> find(ProviderKey provider, String key) {
        return of(provider).stream().filter(stat -> stat.key().equals(key)).findFirst();
    }

    /** The name of a stat of {@code provider}, its key when Catapult does not follow it. */
    public static String name(ProviderKey provider, String key) {
        return find(provider, key).map(Stat::name).orElse(key);
    }

    private static Map<ProviderKey, List<Stat>> build() {
        Map<ProviderKey, List<Stat>> all = new LinkedHashMap<>();
        all.put(ProviderKey.STEAM, List.of(new Stat("achievements", "Succès débloqués", true)));
        all.put(ProviderKey.XBOX, List.of(new Stat("gamerscore", "Gamerscore (jeu)", true)));
        all.put(ProviderKey.RETROACHIEVEMENTS, List.of(new Stat("points", "Points", true),
                new Stat("hardcorePoints", "Points hardcore", true)));
        all.put(ProviderKey.BLIZZARD, List.of(new Stat("level", "Niveau", true),
                new Stat("equippedItemLevel", "Niveau d'objet équipé", true),
                new Stat("mythicRating", "Cote Mythique+", true),
                new Stat("achievementPoints", "Points de hauts faits", true),
                new Stat("paragonLevel", "Niveau de parangon", true)));
        all.put(ProviderKey.BUNGIE, List.of(new Stat("guardianRank", "Rang de gardien", true),
                new Stat("triumphScore", "Score de triomphes", true), new Stat("light", "Lumière", true)));
        all.put(ProviderKey.RIOT, List.of(new Stat("solo", "Classé solo/duo", false),
                new Stat("flex", "Classé flexible", false), new Stat("tft", "Classé TFT", false)));
        all.put(ProviderKey.FACEIT, List.of(new Stat("elo", "Elo", true), new Stat("skillLevel", "Niveau FACEIT", true)));
        List<Stat> chess = new java.util.ArrayList<>();
        CHESSCOM.forEach(cadence -> chess.add(new Stat("chesscom." + cadence, "Chess.com " + cadence, true)));
        LICHESS.forEach(cadence -> chess.add(new Stat("lichess." + cadence, "Lichess " + cadence, true)));
        all.put(ProviderKey.CHESS, List.copyOf(chess));
        all.put(ProviderKey.OSU, List.of(new Stat("pp", "PP", true), new Stat("globalRank", "Rang mondial", true)));
        all.put(ProviderKey.HYPIXEL, List.of(new Stat("networkLevel", "Niveau Hypixel", true),
                new Stat("bedwarsStars", "Étoiles BedWars", true), new Stat("skywarsStars", "Étoiles SkyWars", true)));
        all.put(ProviderKey.SUPERCELL, List.of(new Stat("trophies", "Trophées", true)));
        return Map.copyOf(all);
    }
}
