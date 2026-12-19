package fr.enimaloc.catapult.common.template;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Every variable and named condition a text can use, by scope: the stream title ({@link #TITLE}) and one scope per
 * outbound event ({@link #event}), for Twitchat payloads and Discord messages. The single definition the help, the
 * editors, the validation and the renderers derive from.
 */
public final class TemplateCatalog {

    /** The drops ({@code DROP_NAME}, {@code DROP_END}, {@code DROP_ENABLED}). */
    public static final String DROPS_EXPERIMENT = "drops";
    /** The Guest Star guests ({@code GUEST_STARS}, {@code @GUEST_STARS}, {@code HAS_GUEST_STARS}). */
    public static final String GUEST_STARS_EXPERIMENT = "stream.title.guest_stars";
    /** Conditions in the titles (always allowed in the messages). */
    public static final String TITLE_CONDITIONS_EXPERIMENT = "stream.title.conditions";

    /** The variables of the stream, in the title and in every event. */
    public static final List<VariableDef> STREAM_VARIABLES = List.of(
            variable("GAME_NAME", "Elden Ring", null),
            variable("CATEGORY", "Elden Ring", null),
            variable("TITLE", "Chill run, no death", null),
            variable("ORIGINAL_TITLE", "Chill run", null),
            variable("DROP_NAME", "Golden Cape", DROPS_EXPERIMENT),
            variable("DROP_END", "24/12", DROPS_EXPERIMENT),
            variable("GUEST_STARS", "Alice, bob_99", GUEST_STARS_EXPERIMENT),
            variable("@GUEST_STARS", "@Alice, @bob_99", GUEST_STARS_EXPERIMENT));

    /** The named conditions of the stream, in the title and in every event. */
    public static final List<VariableDef> STREAM_CONDITIONS = List.of(
            condition("DROP_ENABLED", DROPS_EXPERIMENT),
            condition("HAS_GAME", null),
            condition("IS_CUSTOM", null),
            condition("IS_INCOMPLETE", null),
            condition("IS_NO_GAME", null),
            condition("HAS_TW", null),
            condition("IS_MATURE", null),
            condition("HAS_GUEST_STARS", GUEST_STARS_EXPERIMENT));

    /** The variables every event has besides the stream's: the channel's Twitch login and the site's address. */
    public static final List<VariableDef> EVENT_CONTEXT_VARIABLES = List.of(
            variable("CHANNEL", "streamer_login", null),
            variable("BASE_URL", "https://catapult.example", null));

    /** The stream title, every experiment open and conditions allowed; see {@link #title(Set)}. */
    public static final TemplateScope TITLE = new TemplateScope("title", STREAM_VARIABLES, STREAM_CONDITIONS, true);

    /** The variables an event can carry, with an example each. */
    private static final Map<String, String> EXAMPLES = Map.ofEntries(
            Map.entry("PREVIOUS_GAME_NAME", "Hades"),
            Map.entry("NOTIFICATION_TITLE", "New on Catapult"),
            Map.entry("NOTIFICATION_BODY", "Your titles can now read your drops."),
            Map.entry("NOTIFICATION_URL", "https://catapult.example/news"),
            Map.entry("NOTIFICATION_LABEL", "Read more"),
            Map.entry("RAIDER", "SomeStreamer"),
            Map.entry("GAMES", "Elden Ring, Hades"),
            Map.entry("SESSION_DURATION", "2h15"),
            Map.entry("PREMIUM_HINT", "Full history with Catapult Premium."),
            Map.entry("PROVIDER", "steam"),
            Map.entry("ACHIEVEMENT_NAME", "Elden Lord"),
            Map.entry("ACHIEVEMENT_DESCRIPTION", "Achieved the Elden Lord ending"),
            Map.entry("RARITY", "12.3%"),
            Map.entry("POINTS", "50"),
            Map.entry("STAT_NAME", "Wins"),
            Map.entry("OLD_VALUE", "99"),
            Map.entry("NEW_VALUE", "100"),
            Map.entry("THRESHOLD", "100"),
            Map.entry("RESULT", "win"),
            Map.entry("SUMMARY", "Victory 13-9 on Mirage"),
            Map.entry("CHAMPION", "Ahri"),
            Map.entry("KDA", "8/2/11"),
            Map.entry("LP_DELTA", "+18"),
            Map.entry("MAP", "de_mirage"),
            Map.entry("SCORE", "13-9"),
            Map.entry("ELO_DELTA", "+12"),
            Map.entry("PP", "245"),
            Map.entry("ACCURACY", "98.5"),
            Map.entry("RANK", "Gold II"),
            Map.entry("OPPONENT", "opponent_42"),
            Map.entry("RATING_DELTA", "+8"),
            Map.entry("KILLS", "21"),
            Map.entry("DEATHS", "12"),
            Map.entry("ASSISTS", "5"),
            Map.entry("MVPS", "4"),
            Map.entry("MODE", "competitive"),
            Map.entry("HERO", "Invoker"),
            Map.entry("WEAPON", "ak47"),
            Map.entry("HEADSHOT", "true"),
            Map.entry("ROUND_KILL", "2"),
            Map.entry("STREAK", "5"),
            Map.entry("ROUND", "17"),
            Map.entry("LABEL", "Triple kill"),
            Map.entry("REASON", "bomb_defused"),
            Map.entry("BY_MEMBER", "true"),
            Map.entry("BY", "teammate_1"),
            Map.entry("SIDE", "CT"),
            Map.entry("AGAINST", "3"),
            Map.entry("TEAMMATE", "teammate_1"),
            Map.entry("LEVEL", "6"),
            Map.entry("ULTIMATE", "true"),
            Map.entry("ITEM", "Black King Bar"),
            Map.entry("TEAM", "radiant"),
            Map.entry("SNATCHED", "false"),
            Map.entry("FROM", "teammate_1"),
            Map.entry("AMOUNT", "150"),
            Map.entry("BUILDING", "Tier 1 tower"));

    private static final List<String> MATCH = List.of("PROVIDER", "RESULT", "SUMMARY", "CHAMPION", "KDA",
            "LP_DELTA", "MAP", "SCORE", "ELO_DELTA", "PP", "ACCURACY", "RANK", "OPPONENT", "RATING_DELTA", "KILLS",
            "DEATHS", "ASSISTS", "MVPS", "MODE", "HERO");
    private static final List<String> STAT = List.of("PROVIDER", "STAT_NAME", "OLD_VALUE", "NEW_VALUE");
    /** What every live game event (Game State Integration) carries before its own detail. */
    private static final List<String> LIVE = List.of("PROVIDER", "SUMMARY");

    /**
     * An event: its Twitchat key, its outbound wire name (its scope's name for an event only Twitchat gets) and the
     * variables it adds to the stream's.
     */
    private record Event(String twitchatKey, String wire, List<String> own, boolean twitchatOnly) {
        Event(String twitchatKey, String wire, List<String> own) {
            this(twitchatKey, wire, own, false);
        }
    }

    /** In the order the events are shown; the notification and the raid from outside Catapult are Twitchat's only. */
    private static final List<Event> EVENTS = List.of(
            new Event("CATEGORY_CHANGED_BY_CATAPULT", "category.changed_by_catapult", List.of("PREVIOUS_GAME_NAME")),
            new Event("CATEGORY_CHANGED_MANUALLY", "category.changed_manually", List.of("PREVIOUS_GAME_NAME")),
            new Event("STREAM_STARTED", "stream.started", List.of()),
            new Event("BOT_ENABLED", "bot.enabled", List.of()),
            new Event("BOT_DISABLED", "bot.disabled", List.of()),
            new Event("NO_GAME_DETECTED", "game.none_detected", List.of()),
            new Event("NOTIFICATION", "notification", List.of("NOTIFICATION_TITLE", "NOTIFICATION_BODY",
                    "NOTIFICATION_URL", "NOTIFICATION_LABEL"), true),
            new Event("RAIDED_BY_MEMBER", "raid.received_from_member", List.of("RAIDER", "GAMES", "SESSION_DURATION")),
            new Event("RAIDED_BY_EXTERNAL", "raid.received_from_external",
                    List.of("RAIDER", "GAMES", "SESSION_DURATION", "PREMIUM_HINT"), true),
            new Event("ACHIEVEMENT_UNLOCKED", "achievement.unlocked", List.of("PROVIDER", "ACHIEVEMENT_NAME",
                    "ACHIEVEMENT_DESCRIPTION", "RARITY", "POINTS")),
            new Event("STAT_CHANGED", "stats.changed", STAT),
            new Event("STAT_THRESHOLD_CROSSED", "stats.threshold_crossed", concat(STAT, List.of("THRESHOLD"))),
            new Event("MATCH_ENDED", "match.ended", MATCH),
            live("KILL_SCORED", "kill.scored", "WEAPON", "HEADSHOT", "ROUND_KILL", "STREAK"),
            live("PLAYER_DIED", "player.died", "SCORE", "ROUND"),
            live("ASSIST_MADE", "assist.made"),
            live("MULTIKILL_SCORED", "multikill.scored", "KILLS", "LABEL"),
            live("KILLSTREAK_REACHED", "killstreak.reached", "STREAK", "LABEL"),
            live("ROUND_WON", "round.won", "SCORE", "REASON", "ROUND"),
            live("ROUND_LOST", "round.lost", "SCORE", "REASON", "ROUND"),
            live("MVP_EARNED", "mvp.earned"),
            live("BOMB_PLANTED", "bomb.planted", "BY_MEMBER", "BY", "SIDE"),
            live("BOMB_DEFUSED", "bomb.defused", "BY_MEMBER", "BY", "SIDE"),
            live("BOMB_EXPLODED", "bomb.exploded", "BY_MEMBER", "BY", "SIDE"),
            live("CLUTCH_WON", "clutch.won", "AGAINST"),
            live("OPENING_KILL", "opening.kill", "WEAPON"),
            live("TEAMMATE_ACE", "teammate.ace", "TEAMMATE"),
            live("MATCH_STARTED", "match.started", "MAP", "MODE", "HERO"),
            live("HERO_LEVEL_UP", "hero.level_up", "LEVEL", "ULTIMATE"),
            live("ITEM_PURCHASED", "item.purchased", "ITEM"),
            live("ROSHAN_KILLED", "roshan.killed", "TEAM"),
            live("AEGIS_PICKED_UP", "aegis.picked_up", "SNATCHED"),
            live("TIP_RECEIVED", "tip.received", "FROM", "AMOUNT"),
            live("BUILDING_LOST", "building.lost", "BUILDING"),
            live("BUYBACK_USED", "buyback.used"));

    private static final Map<String, TemplateScope> BY_WIRE = new LinkedHashMap<>();
    /** The scopes of the events only Twitchat gets: no webhook subscribes to them. */
    private static final Set<String> TWITCHAT_ONLY_WIRES = new HashSet<>();
    private static final Map<String, String> WIRE_BY_TWITCHAT = new LinkedHashMap<>();
    private static final Map<String, List<String>> OWN_BY_TWITCHAT = new LinkedHashMap<>();

    static {
        for (Event event : EVENTS) {
            List<VariableDef> variables = new ArrayList<>(STREAM_VARIABLES);
            variables.addAll(EVENT_CONTEXT_VARIABLES);
            event.own().forEach(name -> variables.add(variable(name, EXAMPLES.get(name), null)));
            BY_WIRE.put(event.wire(), new TemplateScope("event:" + event.wire(), variables, STREAM_CONDITIONS, true));
            WIRE_BY_TWITCHAT.put(event.twitchatKey(), event.wire());
            OWN_BY_TWITCHAT.put(event.twitchatKey(), event.own());
            if (event.twitchatOnly()) TWITCHAT_ONLY_WIRES.add(event.wire());
        }
    }

    /**
     * The variable names of the event messages before this language (camelCase), and what they are now. Only the
     * names an event knew; {@code title}, {@code body}, {@code ctaUrl} and {@code ctaLabel} were the notification's.
     * The raid from outside Catapult's ({@code raider}, {@code games}, {@code sessionDuration}, {@code premiumHint})
     * came after this language was designed but shipped before it, so they are legacy names too.
     */
    public static final Map<String, String> LEGACY_EVENT_NAMES = legacyEventNames();

    /** The variables a title read before this language: any other {@code {{NAME}}} stayed as typed. */
    public static final Set<String> LEGACY_TITLE_NAMES = Set.of("GAME", "CATEGORY", "TITLE", "ORIGINAL_TITLE",
            "DROP_NAME", "DROP_END", "GUEST_STARS", "@GUEST_STARS");

    private TemplateCatalog() {
    }

    /**
     * The title of a member whose open experiments are {@code open}: conditions only with
     * {@value #TITLE_CONDITIONS_EXPERIMENT}, and the drops with them only, as the title has always read them.
     */
    public static TemplateScope title(Set<String> open) {
        boolean conditions = open.contains(TITLE_CONDITIONS_EXPERIMENT);
        Set<String> offered = new HashSet<>(open);
        if (!conditions) offered.remove(DROPS_EXPERIMENT);
        return TITLE.forExperiments(offered).withConditions(conditions);
    }

    /**
     * The scope of the event sent as {@code outboundWireName} ({@code match.ended}), {@code notification} for
     * Twitchat's notification; every experiment open.
     *
     * @throws IllegalArgumentException for an unknown name
     */
    public static TemplateScope event(String outboundWireName) {
        TemplateScope scope = BY_WIRE.get(outboundWireName);
        if (scope == null) throw new IllegalArgumentException("Unknown event: " + outboundWireName);
        return scope;
    }

    /**
     * The scope of the Twitchat event {@code key} ({@code MATCH_ENDED}).
     *
     * @throws IllegalArgumentException for an unknown key
     */
    public static TemplateScope eventForTwitchat(String key) {
        String wire = WIRE_BY_TWITCHAT.get(key);
        if (wire == null) throw new IllegalArgumentException("Unknown Twitchat event: " + key);
        return BY_WIRE.get(wire);
    }

    /** The variables the Twitchat event {@code key} adds to the stream's, CHANNEL and BASE_URL; empty when unknown. */
    public static List<String> ownVariables(String twitchatKey) {
        return OWN_BY_TWITCHAT.getOrDefault(twitchatKey, List.of());
    }

    /** Every outbound event's scope, in order: the ones a webhook can subscribe to (none only Twitchat gets). */
    public static List<TemplateScope> allEvents() {
        return BY_WIRE.entrySet().stream().filter(entry -> !TWITCHAT_ONLY_WIRES.contains(entry.getKey()))
                .map(Map.Entry::getValue).toList();
    }

    /** The scope of every event, Twitchat's only ones included, in order. */
    public static List<TemplateScope> allTwitchatEvents() {
        return List.copyOf(BY_WIRE.values());
    }

    private static Event live(String twitchatKey, String wire, String... detail) {
        return new Event(twitchatKey, wire, concat(LIVE, List.of(detail)));
    }

    private static List<String> concat(List<String> first, List<String> second) {
        return Stream.concat(first.stream(), second.stream()).toList();
    }

    private static VariableDef variable(String name, String example, String experiment) {
        return new VariableDef(name, "template.var." + name, example, experiment);
    }

    private static VariableDef condition(String name, String experiment) {
        return new VariableDef(name, "template.cond." + name, null, experiment);
    }

    private static Map<String, String> legacyEventNames() {
        Map<String, String> names = new LinkedHashMap<>();
        names.put("baseUrl", "BASE_URL");
        names.put("channel", "CHANNEL");
        names.put("gameName", "GAME_NAME");
        names.put("title", "NOTIFICATION_TITLE");
        names.put("body", "NOTIFICATION_BODY");
        names.put("ctaUrl", "NOTIFICATION_URL");
        names.put("ctaLabel", "NOTIFICATION_LABEL");
        for (Event event : EVENTS) {
            for (String name : event.own()) {
                if (!name.startsWith("NOTIFICATION_")) names.putIfAbsent(camel(name), name);
            }
        }
        return Map.copyOf(names);
    }

    /** {@code LP_DELTA} → {@code lpDelta}. */
    private static String camel(String snake) {
        StringBuilder out = new StringBuilder();
        boolean upper = false;
        for (char ch : snake.toCharArray()) {
            if (ch == '_') {
                upper = true;
            } else {
                out.append(upper ? ch : Character.toLowerCase(ch));
                upper = false;
            }
        }
        return out.toString();
    }
}
