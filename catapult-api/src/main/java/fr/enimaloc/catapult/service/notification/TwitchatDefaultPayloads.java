package fr.enimaloc.catapult.service.notification;

import fr.enimaloc.catapult.common.dto.twitchat.TwitchatActionType;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The canonical French copy for every Twitchat notification Catapult sends — this is exactly
 * what Catapult sent before event actions were configurable. The source of the pre-filled event
 * actions (see {@link TwitchatEventDefaults}).
 */
public final class TwitchatDefaultPayloads {

    /** The live game events (Game State Integration): one sentence each, off until the member adds it. */
    public static final List<TwitchatNotificationEventType> LIVE = List.of(TwitchatNotificationEventType.KILL_SCORED,
            TwitchatNotificationEventType.PLAYER_DIED, TwitchatNotificationEventType.ASSIST_MADE,
            TwitchatNotificationEventType.MULTIKILL_SCORED, TwitchatNotificationEventType.KILLSTREAK_REACHED,
            TwitchatNotificationEventType.ROUND_WON, TwitchatNotificationEventType.ROUND_LOST,
            TwitchatNotificationEventType.MVP_EARNED, TwitchatNotificationEventType.BOMB_PLANTED,
            TwitchatNotificationEventType.BOMB_DEFUSED, TwitchatNotificationEventType.BOMB_EXPLODED,
            TwitchatNotificationEventType.CLUTCH_WON, TwitchatNotificationEventType.OPENING_KILL,
            TwitchatNotificationEventType.TEAMMATE_ACE, TwitchatNotificationEventType.MATCH_STARTED,
            TwitchatNotificationEventType.HERO_LEVEL_UP, TwitchatNotificationEventType.ITEM_PURCHASED,
            TwitchatNotificationEventType.ROSHAN_KILLED, TwitchatNotificationEventType.AEGIS_PICKED_UP,
            TwitchatNotificationEventType.TIP_RECEIVED, TwitchatNotificationEventType.BUILDING_LOST,
            TwitchatNotificationEventType.BUYBACK_USED);

    private static final Map<TwitchatNotificationEventType, TwitchatDefaultPayload> FIXED = Map.ofEntries(
            Map.entry(TwitchatNotificationEventType.CATEGORY_CHANGED_BY_CATAPULT, new TwitchatDefaultPayload(
                    "Catapult a changé la catégorie en {{GAME_NAME}}.", "message", "change", "Catapult",
                    orderedActions(
                            TwitchatActionType.REVERT_CATEGORY, new TwitchatActionDefault("Revert", "secondary"),
                            TwitchatActionType.DISABLE_BOT, new TwitchatActionDefault("Désactiver le bot", "alert")
                    ))),
            Map.entry(TwitchatNotificationEventType.CATEGORY_CHANGED_MANUALLY, new TwitchatDefaultPayload(
                    "Catégorie changée manuellement en {{GAME_NAME}}.", "message", "user", "Catapult",
                    orderedActions(
                            TwitchatActionType.BIND_GAME_CATEGORY,
                            new TwitchatActionDefault("Définir par défaut pour ce jeu", "primary"),
                            TwitchatActionType.REVERT_TO_APP_CATEGORY,
                            new TwitchatActionDefault("Retour à la catégorie de l'app", "secondary")
                    ))),
            Map.entry(TwitchatNotificationEventType.STREAM_STARTED, new TwitchatDefaultPayload(
                    "Le bot Catapult est actif.", "message", "live", "Catapult",
                    orderedActions(TwitchatActionType.DISABLE_BOT, new TwitchatActionDefault("Désactiver le bot", "alert")))),
            Map.entry(TwitchatNotificationEventType.BOT_ENABLED, new TwitchatDefaultPayload(
                    "Le bot a été activé.", "message", "online", "Catapult",
                    orderedActions(TwitchatActionType.DISABLE_BOT,
                            new TwitchatActionDefault("Désactiver le bot", "secondary")))),
            Map.entry(TwitchatNotificationEventType.BOT_DISABLED, new TwitchatDefaultPayload(
                    "Le bot a été désactivé.", "message", "offline", "Catapult",
                    orderedActions(TwitchatActionType.ENABLE_BOT,
                            new TwitchatActionDefault("Réactiver le bot", "secondary")))),
            Map.entry(TwitchatNotificationEventType.NO_GAME_DETECTED, new TwitchatDefaultPayload(
                    "Aucun jeu détecté.", "message", "info", "Catapult",
                    new LinkedHashMap<>())),
            // Plain text body; {{NOTIFICATION_URL}} is empty for a notification without a call to action.
            Map.entry(TwitchatNotificationEventType.NOTIFICATION, new TwitchatDefaultPayload(
                    "[Catapult] {{NOTIFICATION_TITLE}} — {{NOTIFICATION_BODY}} {{NOTIFICATION_URL}}",
                    "message", "info", "Catapult",
                    new LinkedHashMap<>())),
            // {{GAMES}}: one line per (category, game) of the raider's session, see SessionRecap#gamesText.
            Map.entry(TwitchatNotificationEventType.RAIDED_BY_MEMBER, new TwitchatDefaultPayload(
                    "Pendant sa session de stream, {{RAIDER}} a joué à :\n{{GAMES}}", "message", "raid", "Catapult",
                    new LinkedHashMap<>())),
            // Same lines, but approximate (read from Helix): {{PREMIUM_HINT}} is empty unless a premium upsell applies.
            Map.entry(TwitchatNotificationEventType.RAIDED_BY_EXTERNAL, new TwitchatDefaultPayload(
                    "Pendant sa session de stream, {{RAIDER}} a joué à :\n{{GAMES}}\nDonnées approximatives : "
                            + "{{RAIDER}} n'utilise pas Catapult, propose-lui d'essayer ! {{PREMIUM_HINT}}",
                    "message", "raid", "Catapult", new LinkedHashMap<>())),
            Map.entry(TwitchatNotificationEventType.ACHIEVEMENT_UNLOCKED, new TwitchatDefaultPayload(
                    "{{ACHIEVEMENT_NAME}} débloqué sur {{GAME_NAME}} !", "message", "achievement", "Catapult",
                    new LinkedHashMap<>())),
            Map.entry(TwitchatNotificationEventType.STAT_CHANGED, new TwitchatDefaultPayload(
                    "{{STAT_NAME}} : {{OLD_VALUE}} → {{NEW_VALUE}}", "message", "info", "Catapult",
                    new LinkedHashMap<>())),
            Map.entry(TwitchatNotificationEventType.STAT_THRESHOLD_CROSSED, new TwitchatDefaultPayload(
                    "{{STAT_NAME}} a passé {{THRESHOLD}} ({{NEW_VALUE}})", "message", "info", "Catapult",
                    new LinkedHashMap<>())),
            Map.entry(TwitchatNotificationEventType.MATCH_ENDED, new TwitchatDefaultPayload(
                    "{{SUMMARY}} sur {{GAME_NAME}}", "message", "info", "Catapult", new LinkedHashMap<>()))
    );

    /** Declared after the lists it is built from (static fields are set in order). */
    public static final Map<TwitchatNotificationEventType, TwitchatDefaultPayload> DEFAULTS = build();

    private static Map<TwitchatNotificationEventType, TwitchatDefaultPayload> build() {
        Map<TwitchatNotificationEventType, TwitchatDefaultPayload> all = new EnumMap<>(FIXED);
        LIVE.forEach(type -> all.put(type, new TwitchatDefaultPayload(
                "{{SUMMARY}} sur {{GAME_NAME}}", "message", "info", "Catapult", new LinkedHashMap<>())));
        return Collections.unmodifiableMap(all);
    }

    // Preserves declaration order for the `actions` map of each event type, so prefill/UI
    // consumers iterating it (e.g. ApiTwitchatWidgetController) get a stable, deterministic
    // order instead of the JVM-randomized iteration of Map.of(...).
    private static Map<TwitchatActionType, TwitchatActionDefault> orderedActions(
            TwitchatActionType type, TwitchatActionDefault def) {
        Map<TwitchatActionType, TwitchatActionDefault> ordered = new LinkedHashMap<>();
        ordered.put(type, def);
        return ordered;
    }

    private static Map<TwitchatActionType, TwitchatActionDefault> orderedActions(
            TwitchatActionType type1, TwitchatActionDefault def1,
            TwitchatActionType type2, TwitchatActionDefault def2) {
        Map<TwitchatActionType, TwitchatActionDefault> ordered = new LinkedHashMap<>();
        ordered.put(type1, def1);
        ordered.put(type2, def2);
        return ordered;
    }

    private TwitchatDefaultPayloads() {
    }
}
