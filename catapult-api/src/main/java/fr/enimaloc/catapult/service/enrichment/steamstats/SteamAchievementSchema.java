package fr.enimaloc.catapult.service.enrichment.steamstats;

import java.util.List;

/** The achievements and stats an app defines, in the language asked ({@code GetSchemaForGame}). */
public record SteamAchievementSchema(List<Definition> achievements, List<StatDefinition> stats) {

    /** {@code stats} is null in an entry cached before it existed. */
    public SteamAchievementSchema {
        achievements = achievements == null ? List.of() : achievements;
        stats = stats == null ? List.of() : stats;
    }

    /** Without the stats. */
    public SteamAchievementSchema(List<Definition> achievements) {
        this(achievements, List.of());
    }

    /** One stat the app publishes per player: its API name and what to show (the name when it has none). */
    public record StatDefinition(String name, String displayName) {
    }

    /** One achievement: its API name, texts and the two icons (unlocked, locked). */
    public record Definition(String apiName, String displayName, String description, String icon,
                             String iconGray, boolean hidden) {
    }
}
