package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static fr.enimaloc.catapult.domain.gameevents.EventLineKind.*;

/** A game that reports what happens in it as it happens (Game State Integration), by its Steam app id. */
public enum GsiGame {
    CS2("730", "cs2", List.of(KILL_SCORED, PLAYER_DIED, ASSIST_MADE, MULTIKILL_SCORED, ROUND_WON, ROUND_LOST,
            MVP_EARNED, BOMB_PLANTED, BOMB_DEFUSED, BOMB_EXPLODED, CLUTCH_WON, OPENING_KILL, TEAMMATE_ACE,
            MATCH_STARTED)),
    DOTA2("570", "dota2", List.of(KILL_SCORED, PLAYER_DIED, ASSIST_MADE, MULTIKILL_SCORED, KILLSTREAK_REACHED,
            MATCH_STARTED, HERO_LEVEL_UP, ITEM_PURCHASED, ROSHAN_KILLED, AEGIS_PICKED_UP, TIP_RECEIVED,
            BUILDING_LOST, BUYBACK_USED));

    private final String appId;
    private final String slug;
    private final List<EventLineKind> lines;

    GsiGame(String appId, String slug, List<EventLineKind> lines) {
        this.appId = appId;
        this.slug = slug;
        this.lines = lines;
    }

    public String appId() {
        return appId;
    }

    public String slug() {
        return slug;
    }

    /** The live lines of its card (its match end, a fixed line, is forced available beside them). */
    public List<EventLineKind> lines() {
        return lines;
    }

    public static Optional<GsiGame> ofAppId(String appId) {
        return Arrays.stream(values()).filter(game -> game.appId.equals(appId)).findFirst();
    }

    public static Optional<GsiGame> ofSlug(String slug) {
        return Arrays.stream(values()).filter(game -> game.slug.equals(slug)).findFirst();
    }

    /** The game of a Steam binding; no other source has one. */
    public static Optional<GsiGame> of(GameBinding.SourceType sourceType, String sourceId) {
        return sourceType == GameBinding.SourceType.STEAM ? ofAppId(sourceId) : Optional.empty();
    }
}
