package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.DestinationDto;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.DestinationRef;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.EventLineDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventStatOptionDto;
import fr.enimaloc.catapult.common.dto.gameevents.GsiSetupDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookUsageDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.service.CustomBindingSave;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * The game cards' event rules of the mock and where their events go (cards and defaults), kept in memory, with the
 * same refusals as catapult-api. Every fixed line is available on every card (the mock knows no game's sources), a
 * card line follows ALL_GAMES and the INCOMPLETE block follows ALL_GAMES too.
 */
class MockGameEvents {

    /**
     * What the member can route to, read from the rest of the mock: their webhooks, whether their Twitchat widget is
     * connected, and which Twitchat event types (ACHIEVEMENT_UNLOCKED...) have an enabled action.
     */
    record Destinations(List<WebhookDto> webhooks, boolean twitchat, Predicate<String> twitchatAction) {
    }

    /** One line; a rule's carries its id, a default's no card. */
    private record LineKey(String scope, UUID bindingId, String kind, UUID ruleId) {
    }

    private static final List<String> FIXED = List.of("MATCH_ENDED", "ACHIEVEMENTS", "NOTABLE_STATS");
    /** The live lines (Game State Integration) of the two games that have some, and of the defaults. */
    private static final List<String> CS2_LIVE = List.of("KILL_SCORED", "PLAYER_DIED", "ASSIST_MADE",
            "MULTIKILL_SCORED", "ROUND_WON", "ROUND_LOST", "MVP_EARNED", "BOMB_PLANTED", "BOMB_DEFUSED",
            "BOMB_EXPLODED", "CLUTCH_WON", "OPENING_KILL", "TEAMMATE_ACE", "MATCH_STARTED");
    private static final List<String> DOTA2_LIVE = List.of("KILL_SCORED", "PLAYER_DIED", "ASSIST_MADE",
            "MULTIKILL_SCORED", "KILLSTREAK_REACHED", "MATCH_STARTED", "HERO_LEVEL_UP", "ITEM_PURCHASED",
            "ROSHAN_KILLED", "AEGIS_PICKED_UP", "TIP_RECEIVED", "BUILDING_LOST", "BUYBACK_USED");
    private static final List<String> LIVE = List.of("KILL_SCORED", "PLAYER_DIED", "ASSIST_MADE", "MULTIKILL_SCORED",
            "KILLSTREAK_REACHED", "ROUND_WON", "ROUND_LOST", "MVP_EARNED", "BOMB_PLANTED", "BOMB_DEFUSED",
            "BOMB_EXPLODED", "CLUTCH_WON", "OPENING_KILL", "TEAMMATE_ACE", "MATCH_STARTED", "HERO_LEVEL_UP",
            "ITEM_PURCHASED", "ROSHAN_KILLED", "AEGIS_PICKED_UP", "TIP_RECEIVED", "BUILDING_LOST", "BUYBACK_USED");
    private static final List<String> DEFAULTS = List.of("ALL_GAMES", "INCOMPLETE");

    static final int LIMIT = 10;
    static final List<GameEventStatOptionDto> OPTIONS = List.of(
            new GameEventStatOptionDto("steam", "achievements", "Succès débloqués", true),
            new GameEventStatOptionDto("steam", "total_kills", "Kills", true),
            new GameEventStatOptionDto("xbox", "gamerscore", "Gamerscore (jeu)", true),
            new GameEventStatOptionDto("retroachievements", "points", "Points", true),
            new GameEventStatOptionDto("faceit", "elo", "Elo", true),
            new GameEventStatOptionDto("faceit", "skillLevel", "Niveau FACEIT", true),
            new GameEventStatOptionDto("riot", "solo", "Classé solo/duo", false),
            new GameEventStatOptionDto("osu", "pp", "PP", true));

    private final Map<UUID, List<GameEventRuleDto>> rules = new ConcurrentHashMap<>();
    /** The customized lines and their destinations, in the order they were customized. */
    private final Map<LineKey, Set<DestinationRef>> lines = new LinkedHashMap<>();
    /** The cards' names, for the usages of a webhook. */
    private final Map<UUID, String> gameNames = new ConcurrentHashMap<>();

    synchronized CustomBindingSave<GameEventRulesStateDto> state(UUID bindingId) {
        return new CustomBindingSave<>(200, new GameEventRulesStateDto(List.copyOf(of(bindingId)), OPTIONS, LIMIT),
                null);
    }

    synchronized CustomBindingSave<GameEventRuleDto> add(UUID bindingId, GameEventRuleRequest request) {
        Optional<GameEventStatOptionDto> stat = OPTIONS.stream()
                .filter(option -> option.provider().equals(request.provider())
                        && option.statKey().equals(request.statKey())).findFirst();
        boolean half = (request.threshold() == null) != (request.direction() == null);
        if (stat.isEmpty() || half || request.threshold() != null && !stat.get().numeric()) {
            return new CustomBindingSave<>(400, null, ErrorCode.INVALID);
        }
        List<GameEventRuleDto> card = of(bindingId);
        if (card.size() >= LIMIT) {
            return new CustomBindingSave<>(409, null, ErrorCode.LIMIT_REACHED);
        }
        GameEventRuleDto rule = new GameEventRuleDto(UUID.randomUUID(), request.provider(), request.statKey(),
                stat.get().label(), request.threshold(), request.direction());
        card.add(rule);
        return new CustomBindingSave<>(201, rule, null);
    }

    synchronized int delete(UUID bindingId, UUID ruleId) {
        lines.keySet().removeIf(key -> ruleId.equals(key.ruleId()));
        return of(bindingId).removeIf(rule -> rule.id().equals(ruleId)) ? 204 : 404;
    }

    synchronized CustomBindingSave<EventRoutesStateDto> routes(UUID bindingId, String gameName,
                                                               Destinations destinations) {
        remember(bindingId, gameName);
        List<EventLineDto> dtos = new ArrayList<>();
        FIXED.forEach(kind -> dtos.add(fixed("BINDING", bindingId, kind, destinations)));
        liveOf(gameName).forEach(kind -> dtos.add(fixed("BINDING", bindingId, kind, destinations)));
        for (GameEventRuleDto rule : of(bindingId)) {
            dtos.add(new EventLineDto("BINDING", "RULE", rule.id(), label(rule), true, true, List.of(),
                    List.copyOf(lines.getOrDefault(ruleKey(bindingId, rule.id()), Set.of())),
                    destinations.twitchatAction().test(rule.threshold() == null ? "STAT_CHANGED"
                            : "STAT_THRESHOLD_CROSSED"), null));
        }
        return ok(new EventRoutesStateDto(columns(destinations), dtos, gsiGameOf(gameName)));
    }

    synchronized CustomBindingSave<EventRoutesStateDto> setRoute(UUID bindingId, String gameName,
                                                                 EventRouteRequest request, Destinations destinations) {
        remember(bindingId, gameName);
        if (request.scope() != null && !"BINDING".equals(request.scope())) {
            return refused(400, ErrorCode.INVALID);
        }
        LineKey key;
        if ("RULE".equals(request.kind())) {
            boolean known = request.ruleId() != null
                    && of(bindingId).stream().anyMatch(rule -> rule.id().equals(request.ruleId()));
            if (!known) {
                return refused(404, ErrorCode.NOT_FOUND);
            }
            key = ruleKey(bindingId, request.ruleId());
        } else if (FIXED.contains(request.kind()) || LIVE.contains(request.kind())) {
            key = new LineKey("BINDING", bindingId, request.kind(), null);
        } else {
            return refused(400, ErrorCode.INVALID);
        }
        CustomBindingSave<EventRoutesStateDto> refusal = tick(key, request, destinations);
        return refusal != null ? refusal : routes(bindingId, gameName, destinations);
    }

    synchronized CustomBindingSave<EventRoutesStateDto> resetRoute(UUID bindingId, EventLineResetRequest request,
                                                                   Destinations destinations) {
        if (request.scope() != null && !"BINDING".equals(request.scope()) || !routable(request.kind())) {
            return refused(400, ErrorCode.INVALID);
        }
        lines.remove(new LineKey("BINDING", bindingId, request.kind(), null));
        return routes(bindingId, gameNames.get(bindingId), destinations);
    }

    synchronized CustomBindingSave<EventRoutesStateDto> defaults(Destinations destinations) {
        List<EventLineDto> dtos = new ArrayList<>();
        DEFAULTS.forEach(scope -> {
            FIXED.forEach(kind -> dtos.add(fixed(scope, null, kind, destinations)));
            LIVE.forEach(kind -> dtos.add(fixed(scope, null, kind, destinations)));
        });
        return ok(new EventRoutesStateDto(columns(destinations), dtos));
    }

    synchronized CustomBindingSave<EventRoutesStateDto> setDefault(EventRouteRequest request,
                                                                   Destinations destinations) {
        if (!DEFAULTS.contains(request.scope()) || !routable(request.kind())) {
            return refused(400, ErrorCode.INVALID);
        }
        CustomBindingSave<EventRoutesStateDto> refusal = tick(new LineKey(request.scope(), null, request.kind(),
                null), request, destinations);
        return refusal != null ? refusal : defaults(destinations);
    }

    synchronized CustomBindingSave<EventRoutesStateDto> resetDefault(EventLineResetRequest request,
                                                                     Destinations destinations) {
        if (!DEFAULTS.contains(request.scope()) || !routable(request.kind())) {
            return refused(400, ErrorCode.INVALID);
        }
        lines.remove(new LineKey(request.scope(), null, request.kind(), null));
        return defaults(destinations);
    }

    /** Where {@code webhookId} is routed, cards first, as catapult-api lists them. */
    synchronized List<WebhookUsageDto> usagesOf(UUID webhookId) {
        DestinationRef ref = new DestinationRef("WEBHOOK", webhookId);
        List<String> scopes = List.of("BINDING", "ALL_GAMES", "INCOMPLETE");
        return lines.entrySet().stream().filter(entry -> entry.getValue().contains(ref)).map(Map.Entry::getKey)
                .sorted(Comparator.comparing((LineKey key) -> scopes.indexOf(key.scope()))
                        .thenComparing(key -> key.bindingId() == null ? ""
                                : gameNames.getOrDefault(key.bindingId(), ""))
                        .thenComparing(key -> List.of("MATCH_ENDED", "ACHIEVEMENTS", "NOTABLE_STATS", "RULE")
                                .indexOf(key.kind())).thenComparing(LineKey::kind))
                .map(key -> new WebhookUsageDto(key.scope(), key.bindingId(),
                        key.bindingId() == null ? null : gameNames.get(key.bindingId()), key.kind(),
                        key.ruleId() == null ? null : ruleLabel(key.bindingId(), key.ruleId())))
                .toList();
    }

    /**
     * Ticks or unticks one destination; a fixed line that follows its default starts from what it follows. Null
     * when done, else the refusal.
     */
    private CustomBindingSave<EventRoutesStateDto> tick(LineKey key, EventRouteRequest request,
                                                        Destinations destinations) {
        if (request.on() == null || !List.of("TWITCHAT", "WEBHOOK").contains(request.destination())
                || "WEBHOOK".equals(request.destination()) && request.webhookId() == null) {
            return refused(400, ErrorCode.INVALID);
        }
        boolean owned = destinations.webhooks().stream().anyMatch(webhook -> webhook.id().equals(request.webhookId()));
        if ("WEBHOOK".equals(request.destination()) && !owned) {
            return refused(404, ErrorCode.NOT_FOUND);
        }
        DestinationRef ref = new DestinationRef(request.destination(),
                "WEBHOOK".equals(request.destination()) ? request.webhookId() : null);
        Set<DestinationRef> routes = lines.computeIfAbsent(key, k -> new LinkedHashSet<>(inherited(k)));
        if (request.on()) {
            routes.add(ref);
        } else {
            routes.remove(ref);
        }
        return null;
    }

    private EventLineDto fixed(String scope, UUID bindingId, String kind, Destinations destinations) {
        Set<DestinationRef> own = lines.get(new LineKey(scope, bindingId, kind, null));
        return new EventLineDto(scope, kind, null, null, true, own != null,
                inherited(new LineKey(scope, bindingId, kind, null)), own == null ? List.of() : List.copyOf(own),
                destinations.twitchatAction().test(switch (kind) {
                    case "MATCH_ENDED" -> "MATCH_ENDED";
                    case "ACHIEVEMENTS" -> "ACHIEVEMENT_UNLOCKED";
                    case "NOTABLE_STATS" -> "STAT_CHANGED";
                    default -> kind;
                }), LIVE.contains(kind) ? "live" : null);
    }

    private static boolean routable(String kind) {
        return FIXED.contains(kind) || LIVE.contains(kind);
    }

    /** The live lines of a card by its game's name: only those two games report as they play. */
    private static List<String> liveOf(String gameName) {
        return switch (gameName == null ? "" : gameName) {
            case "Counter-Strike 2" -> CS2_LIVE;
            case "Dota 2" -> DOTA2_LIVE;
            default -> List.of();
        };
    }

    /** The Game State Integration slug of a card's game; null for the games that do not report live. */
    private static String gsiGameOf(String gameName) {
        return switch (gameName == null ? "" : gameName) {
            case "Counter-Strike 2" -> "cs2";
            case "Dota 2" -> "dota2";
            default -> null;
        };
    }

    private boolean gsiToken;
    private String gsiTokenValue = "cat_mock";

    /** Counter-Strike 2 reports as soon as there is a token; Dota 2 never does. */
    synchronized GsiSetupDto gsiSetup() {
        Map<String, GsiSetupDto.GsiGameStatusDto> games = new LinkedHashMap<>();
        games.put("cs2", new GsiSetupDto.GsiGameStatusDto(gsiToken ? Instant.now().minusSeconds(12) : null));
        games.put("dota2", new GsiSetupDto.GsiGameStatusDto(null));
        return new GsiSetupDto(gsiToken, games);
    }

    synchronized void regenerateGsiToken() {
        gsiToken = true;
        gsiTokenValue = "cat_mock_" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** A stand-in file made with the mock's token (a download creates the token); null for an unknown game. */
    synchronized String gsiConfigFile(String game) {
        if (!"cs2".equals(game) && !"dota2".equals(game)) {
            return null;
        }
        gsiToken = true;
        return "\"Catapult Game State Integration\"\n{\n    \"uri\" \"http://localhost:8080/api/gsi\"\n"
                + "    \"auth\"\n    {\n        \"token\" \"" + gsiTokenValue + "\"\n    }\n}\n";
    }

    /** What a fixed line follows: nothing for ALL_GAMES, the ALL_GAMES line otherwise; a rule nothing. */
    private List<DestinationRef> inherited(LineKey key) {
        if (key.ruleId() != null || "ALL_GAMES".equals(key.scope())) {
            return List.of();
        }
        return List.copyOf(lines.getOrDefault(new LineKey("ALL_GAMES", null, key.kind(), null), Set.of()));
    }

    private static List<DestinationDto> columns(Destinations destinations) {
        List<DestinationDto> columns = new ArrayList<>();
        columns.add(new DestinationDto("TWITCHAT", null, "Twitchat", destinations.twitchat()));
        destinations.webhooks().forEach(webhook -> columns.add(new DestinationDto("WEBHOOK", webhook.id(),
                webhook.name(), webhook.enabled())));
        return columns;
    }

    private void remember(UUID bindingId, String gameName) {
        if (gameName != null) {
            gameNames.put(bindingId, gameName);
        }
    }

    private String ruleLabel(UUID bindingId, UUID ruleId) {
        return of(bindingId).stream().filter(rule -> rule.id().equals(ruleId)).findFirst()
                .map(MockGameEvents::label).orElse(null);
    }

    /** As catapult-api names a rule: "Elo >= 2000". */
    private static String label(GameEventRuleDto rule) {
        return rule.threshold() == null ? rule.statName()
                : rule.statName() + " " + ("UP".equals(rule.direction()) ? ">=" : "<=") + " "
                + rule.threshold().stripTrailingZeros().toPlainString();
    }

    private static LineKey ruleKey(UUID bindingId, UUID ruleId) {
        return new LineKey("BINDING", bindingId, "RULE", ruleId);
    }

    private static CustomBindingSave<EventRoutesStateDto> ok(EventRoutesStateDto state) {
        return new CustomBindingSave<>(200, state, null);
    }

    private static CustomBindingSave<EventRoutesStateDto> refused(int status, ErrorCode code) {
        return new CustomBindingSave<>(status, null, code);
    }

    private List<GameEventRuleDto> of(UUID bindingId) {
        return rules.computeIfAbsent(bindingId, id -> new ArrayList<>());
    }
}
