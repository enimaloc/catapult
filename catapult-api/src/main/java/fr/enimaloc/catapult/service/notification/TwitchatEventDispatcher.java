package fr.enimaloc.catapult.service.notification;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatActionType;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatDispatch;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEventActionDto;
import fr.enimaloc.catapult.common.dto.twitchat.TwitchatPayload;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.common.twitchat.TwitchatPayloadRenderer;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.twitchat.TwitchatEventAction;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.event.outbound.GameEventVariables;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEvent;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.ActivityLogService;
import fr.enimaloc.catapult.service.binding.GameBindingLookup;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.dryrun.DryRunRegistry;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import fr.enimaloc.catapult.service.template.EventMessageValues;
import fr.enimaloc.catapult.service.template.StreamVariables;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.BOT_DISABLED;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.BOT_ENABLED;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.CATEGORY_CHANGED_BY_CATAPULT;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.CATEGORY_CHANGED_MANUALLY;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NOTIFICATION;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NO_GAME_DETECTED;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.RAIDED_BY_EXTERNAL;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.RAIDED_BY_MEMBER;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.STREAM_STARTED;

/**
 * Sends each Catapult event's payloads to Twitchat: renders the account's enabled payloads
 * (TwitchatPayloadRenderer) with the event's variables, the stream's ({@link StreamVariables}, read
 * once per dispatch and only when there is a payload) and the Catapult actions applicable right
 * now, then publishes them as one TwitchatDispatch for the owner's pages to send.
 */
@Slf4j
@Component
public class TwitchatEventDispatcher {

    private static final Map<String, String> TEST_GAMES = Map.of("GAME_NAME", "Jeu de test",
            "PREVIOUS_GAME_NAME", "Ancien jeu");
    /** What a test of RAIDED_BY_MEMBER shows in place of a real raider's session. */
    private static final Map<String, String> TEST_RAID = Map.of("RAIDER", "Raideur de test",
            "GAMES", "- Factorio (Factorio) (2h30)\n- Just Chatting (1h)", "SESSION_DURATION", "3h30");
    /** What a test of RAIDED_BY_EXTERNAL shows: the same sample session, with a premium hint. */
    private static final Map<String, String> TEST_EXTERNAL_RAID = Map.of("RAIDER", "Raideur de test",
            "GAMES", "- Factorio (Factorio) (2h30)\n- Just Chatting (1h)", "SESSION_DURATION", "3h30",
            "PREMIUM_HINT", "Historique complet avec Catapult Premium.");
    /** What a test of the notification shows. */
    private static final Map<String, String> TEST_NOTIFICATION = Map.of("NOTIFICATION_TITLE", "Notification de test",
            "NOTIFICATION_BODY", "Un message pour essayer", "NOTIFICATION_URL", "https://catapult.example",
            "NOTIFICATION_LABEL", "Voir");

    /** What a test of a live game event shows. */
    private static final Map<String, String> TEST_LIVE_EVENT = Map.of("GAME_NAME", "Jeu de test", "PROVIDER", "gsi",
            "SUMMARY", "Événement en direct de test", "SCORE", "7-5");
    /** What a test of an achievement or stat event shows. */
    private static final Map<String, String> TEST_GAME_EVENT = Map.ofEntries(Map.entry("GAME_NAME", "Jeu de test"),
            Map.entry("PROVIDER", "steam"), Map.entry("ACHIEVEMENT_NAME", "Succès de test"),
            Map.entry("ACHIEVEMENT_DESCRIPTION", "Un succès pour essayer"), Map.entry("RARITY", "4,2 %"),
            Map.entry("POINTS", "10"), Map.entry("STAT_NAME", "Elo"), Map.entry("OLD_VALUE", "1990"),
            Map.entry("NEW_VALUE", "2010"), Map.entry("THRESHOLD", "2000"), Map.entry("RESULT", "win"),
            Map.entry("SUMMARY", "Victoire en 30 min"), Map.entry("CHAMPION", "Ahri"), Map.entry("KDA", "8/2/11"),
            Map.entry("LP_DELTA", "21"), Map.entry("MAP", "de_mirage"), Map.entry("SCORE", "13-9"),
            Map.entry("ELO_DELTA", "+25"), Map.entry("PP", "312"), Map.entry("ACCURACY", "98,2 %"),
            Map.entry("RANK", "Diamant II"), Map.entry("OPPONENT", "Magnus"), Map.entry("RATING_DELTA", "+8"));

    private static final String DRY_RUN_PREFIX = "[dry run] ";
    private static final String DRY_RUN_MARK = DRY_RUN_PREFIX.stripTrailing();
    private static final Pattern ACTION_PLACEHOLDER = Pattern.compile("\\{\\{\\s*(?i:action)\\s*:[^}]*\\}\\}");

    private final TwitchatWidgetSettingsService widgetSettingsService;
    private final TwitchatActionTokenService actionTokenService;
    private final TwitchatEventActionService eventActionService;
    private final ChannelEventPublisher channelEventPublisher;
    private final GameStateService gameStateService;
    private final GameBindingLookup gameBindingLookup;
    private final DryRunRegistry dryRunRegistry;
    private final ActivityLogService activityLog;
    private final StreamVariables streamVariables;

    public TwitchatEventDispatcher(TwitchatWidgetSettingsService widgetSettingsService,
                                   TwitchatActionTokenService actionTokenService,
                                   TwitchatEventActionService eventActionService,
                                   ChannelEventPublisher channelEventPublisher,
                                   GameStateService gameStateService,
                                   GameBindingLookup gameBindingLookup,
                                   DryRunRegistry dryRunRegistry,
                                   ActivityLogService activityLog,
                                   StreamVariables streamVariables) {
        this.widgetSettingsService = widgetSettingsService;
        this.actionTokenService = actionTokenService;
        this.eventActionService = eventActionService;
        this.channelEventPublisher = channelEventPublisher;
        this.gameStateService = gameStateService;
        this.gameBindingLookup = gameBindingLookup;
        this.dryRunRegistry = dryRunRegistry;
        this.activityLog = activityLog;
        this.streamVariables = streamVariables;
    }

    public void onCategoryChangedByCatapult(UserAccount user, String newGameId, String newGameName,
                                            String previousGameId, String previousGameName) {
        safely(user, "onCategoryChangedByCatapult", () -> {
            Map<TwitchatActionType, Map<String, String>> applicable = new LinkedHashMap<>();
            // No previous category recorded → nothing to revert to.
            if (previousGameId != null) {
                applicable.put(TwitchatActionType.REVERT_CATEGORY,
                        Map.of("gameId", previousGameId, "gameName", nullToEmpty(previousGameName)));
            }
            applicable.put(TwitchatActionType.DISABLE_BOT, Map.of());
            dispatch(user, CATEGORY_CHANGED_BY_CATAPULT, games(newGameName, previousGameName), applicable);
        });
    }

    public void onCategoryChangedManually(UserAccount user, String newGameId, String newGameName, String previousGameName) {
        safely(user, "onCategoryChangedManually", () -> {
            Map<TwitchatActionType, Map<String, String>> applicable = new LinkedHashMap<>();
            // Read-only lookup on purpose: composing a dispatch must never create a binding.
            Optional<GameBinding> existing = gameStateService.getLastKnownGame(user)
                    .flatMap(detected -> gameBindingLookup.findByDetectedGame(user, detected));
            if (existing.isPresent()) {
                GameBinding binding = existing.get();
                applicable.put(TwitchatActionType.BIND_GAME_CATEGORY, Map.of("bindingId", binding.getId().toString(),
                        "newGameId", newGameId, "newGameName", nullToEmpty(newGameName)));
                String appGameId = binding.getTwitchGameId();
                if (appGameId != null && !appGameId.equals(newGameId)) {
                    applicable.put(TwitchatActionType.REVERT_TO_APP_CATEGORY,
                            Map.of("gameId", appGameId, "gameName", nullToEmpty(binding.getTwitchGameName())));
                }
            }
            dispatch(user, CATEGORY_CHANGED_MANUALLY, games(newGameName, previousGameName), applicable);
        });
    }

    public void onStreamStarted(UserAccount user) {
        safely(user, "onStreamStarted", () ->
                dispatch(user, STREAM_STARTED, Map.of(), Map.of(TwitchatActionType.DISABLE_BOT, Map.of())));
    }

    public void onBotToggled(UserAccount user, boolean enabled) {
        safely(user, "onBotToggled", () -> dispatch(user, enabled ? BOT_ENABLED : BOT_DISABLED, Map.of(),
                Map.of(enabled ? TwitchatActionType.DISABLE_BOT : TwitchatActionType.ENABLE_BOT, Map.of())));
    }

    /**
     * A Catapult notification, for a member who opted in to Twitchat: {@code body} as plain text,
     * {@code ctaUrl}/{@code ctaLabel} empty without a call to action. Unlike the other hooks it
     * lets failures through and says whether anything was published, for its caller to count it
     * or keep it pending.
     */
    public boolean onNotification(UserAccount user, String title, String body, String ctaUrl, String ctaLabel) {
        Map<String, String> variables = Map.of("NOTIFICATION_TITLE", nullToEmpty(title),
                "NOTIFICATION_BODY", nullToEmpty(body), "NOTIFICATION_URL", nullToEmpty(ctaUrl),
                "NOTIFICATION_LABEL", nullToEmpty(ctaLabel));
        return dispatch(user, NOTIFICATION, variables, Map.of());
    }

    /**
     * Another Catapult member, {@code raider} (their Twitch display name), raided {@code target}:
     * the games of their session so far.
     */
    public void onRaidedByMember(UserAccount target, String raider, SessionRecap recap) {
        safely(target, "onRaidedByMember", () -> dispatch(target, RAIDED_BY_MEMBER, Map.of(
                "RAIDER", nullToEmpty(raider), "GAMES", recap.gamesText(),
                "SESSION_DURATION", SessionRecap.format(recap.total())), Map.of()));
    }

    /**
     * A channel outside Catapult, {@code raider} (its Twitch display name), raided {@code target}: the approximate
     * games of its session. {@code premiumHint} fills {@code PREMIUM_HINT}, null for none.
     */
    public void onRaidedByExternal(UserAccount target, String raider, SessionRecap recap, String premiumHint) {
        safely(target, "onRaidedByExternal", () -> dispatch(target, RAIDED_BY_EXTERNAL, Map.of(
                "RAIDER", nullToEmpty(raider), "GAMES", recap.gamesText(),
                "SESSION_DURATION", SessionRecap.format(recap.total()),
                "PREMIUM_HINT", nullToEmpty(premiumHint)), Map.of()));
    }

    /** Every channel event reaches Twitchat through here, with the strings its payloads have always had. */
    @EventListener
    public void onOutboundEvent(OutboundEvent event) {
        UserAccount user = event.user();
        // a game event goes only where its card line routes it; a channel event has no targets
        boolean routed = event.targets() == null ? !event.type().gameEvent() : event.targets().twitchat();
        if (!routed) {
            return;
        }
        switch (event.type()) {
            case CATEGORY_CHANGED_BY_CATAPULT -> {
                OutboundData.CategoryChange change = (OutboundData.CategoryChange) event.data();
                OutboundData.GameRef previous = change.previous();
                onCategoryChangedByCatapult(user, change.game().twitchId(), change.game().name(),
                        previous == null ? null : previous.twitchId(), previous == null ? null : previous.name());
            }
            case CATEGORY_CHANGED_MANUALLY -> {
                OutboundData.CategoryChange change = (OutboundData.CategoryChange) event.data();
                onCategoryChangedManually(user, change.game().twitchId(), change.game().name(),
                        change.previous() == null ? null : change.previous().name());
            }
            case STREAM_STARTED -> onStreamStarted(user);
            case BOT_ENABLED -> onBotToggled(user, true);
            case BOT_DISABLED -> onBotToggled(user, false);
            case NO_GAME_DETECTED ->
                    safely(user, "onNoGameDetected", () -> dispatch(user, NO_GAME_DETECTED, Map.of(), Map.of()));
            case RAIDED_BY_MEMBER -> {
                OutboundData.Raid raid = (OutboundData.Raid) event.data();
                onRaidedByMember(user, raid.raiderDisplayName(), raid.recap());
            }
            case ACHIEVEMENT_UNLOCKED, STATS_CHANGED, STATS_THRESHOLD_CROSSED, MATCH_ENDED -> {
                TwitchatNotificationEventType type = switch (event.type()) {
                    case ACHIEVEMENT_UNLOCKED -> TwitchatNotificationEventType.ACHIEVEMENT_UNLOCKED;
                    case STATS_CHANGED -> TwitchatNotificationEventType.STAT_CHANGED;
                    case MATCH_ENDED -> TwitchatNotificationEventType.MATCH_ENDED;
                    default -> TwitchatNotificationEventType.STAT_THRESHOLD_CROSSED;
                };
                Map<String, String> variables = GameEventVariables.of(event.data());
                safely(user, "on" + type, () -> dispatch(user, type, variables, Map.of()));
            }
            case KILL_SCORED, PLAYER_DIED, ASSIST_MADE, MULTIKILL_SCORED, KILLSTREAK_REACHED, ROUND_WON, ROUND_LOST,
                 MVP_EARNED, BOMB_PLANTED, BOMB_DEFUSED, BOMB_EXPLODED, CLUTCH_WON, OPENING_KILL, TEAMMATE_ACE,
                 MATCH_STARTED, HERO_LEVEL_UP, ITEM_PURCHASED, ROSHAN_KILLED, AEGIS_PICKED_UP, TIP_RECEIVED,
                 BUILDING_LOST, BUYBACK_USED -> {
                TwitchatNotificationEventType type = twitchatType(event.type());
                Map<String, String> variables = GameEventVariables.of(event.data());
                safely(user, "on" + type, () -> dispatch(user, type, variables, Map.of()));
            }
        }
    }

    /** The Twitchat event of a live game event: the one of the same name. */
    static TwitchatNotificationEventType twitchatType(OutboundEventType type) {
        if (!type.live()) {
            throw new IllegalArgumentException("Not a live event type: " + type);
        }
        return TwitchatNotificationEventType.valueOf(type.name());
    }

    /**
     * Publishes payloads as currently edited, saved or not, disabled ones included: every
     * Catapult action counts as applicable (so every button shows) and resolves to a random
     * token never written to twitchat_action_token — a click on it fails harmlessly as an
     * unknown token, it can never trigger a real action.
     */
    public void sendTest(UserAccount user, TwitchatNotificationEventType type, List<TwitchatEventActionDto> payloads) {
        if (!widgetSettingsService.isEnabled(user)) {
            throw new ApiProblem(ErrorCode.TWITCHAT_WIDGET_DISABLED,
                    "The Twitchat widget is disabled: enable it to test");
        }
        eventActionService.validate(user, type, payloads);
        TwitchatPayloadRenderer renderer = new TwitchatPayloadRenderer(values(user, type, testVariables(type)),
                EnumSet.allOf(TwitchatActionType.class), action -> UUID.randomUUID().toString());
        List<TwitchatPayload> rendered = new ArrayList<>();
        for (TwitchatEventActionDto payload : payloads) {
            renderer.render(payload.action(), eventActionService.parseData(payload.dataJson())).ifPresent(rendered::add);
        }
        publish(user, type, rendered);
    }

    /** Whether a dispatch was published: none without an enabled widget or payload. */
    private boolean dispatch(UserAccount user, TwitchatNotificationEventType type, Map<String, String> eventVariables,
                             Map<TwitchatActionType, Map<String, String>> applicable) {
        if (!widgetSettingsService.isEnabled(user)) {
            return false;
        }
        List<TwitchatEventAction> rows = eventActionService.enabledActions(user, type);
        if (rows.isEmpty()) {
            return false;
        }
        // A member in dry run only gets Twitchat's private feed: marked messages without any button,
        // every other payload (they act publicly from the member's browser) dropped and logged.
        boolean dryRun = dryRunRegistry.isActive(user.getId());
        Map<TwitchatActionType, Map<String, String>> offered = dryRun ? Map.of() : applicable;
        TwitchatPayloadRenderer renderer = new TwitchatPayloadRenderer(values(user, type, eventVariables), offered.keySet(),
                action -> actionTokenService.generate(user.getId(), action, offered.get(action)).toString());
        List<TwitchatPayload> rendered = new ArrayList<>();
        Set<String> dropped = new LinkedHashSet<>();
        for (TwitchatEventAction row : rows) {
            if (dryRun && !TwitchatPayloadRenderer.CHAT_MESSAGE.equals(row.getAction())) {
                dropped.add(row.getAction());
                continue;
            }
            // A stored row that no longer parses (saved before a check existed, edited in the
            // database) only loses its own payload, never the event's others.
            Map<String, Object> data;
            try {
                data = eventActionService.parseData(row.getDataJson());
            } catch (IllegalArgumentException e) {
                log.warn("Skipping unreadable Twitchat payload {} ({}) of {} for user {}: {}",
                        row.getPosition(), row.getAction(), type, user.getId(), e.getMessage());
                continue;
            }
            renderer.render(row.getAction(), dryRun ? privateOnly(data) : data).ifPresent(rendered::add);
        }
        dropped.forEach(payloadType -> activityLog.addEntry(user.getId(), "INFO",
                "[dry run] would have sent the Twitchat payload " + payloadType));
        if (type == NOTIFICATION) {
            rendered.replaceAll(TwitchatEventDispatcher::withoutTrailingSpace);
        }
        if (dryRun) {
            rendered.replaceAll(TwitchatEventDispatcher::withDryRunPrefix);
        }
        return publish(user, type, rendered);
    }

    private boolean publish(UserAccount user, TwitchatNotificationEventType type, List<TwitchatPayload> payloads) {
        if (payloads.isEmpty()) {
            return false;
        }
        channelEventPublisher.twitchatDispatch(user.getId(), new TwitchatDispatch(user.getTwitchUsername(), type.name(), payloads));
        return true;
    }

    /** What {@code type}'s messages are rendered with: the stream's values, then the event's own. */
    private TemplateValues values(UserAccount user, TwitchatNotificationEventType type,
                                  Map<String, String> eventVariables) {
        return new EventMessageValues(streamVariables.forEvent(user, EventMessageValues.game(eventVariables)),
                eventVariables, TemplateCatalog.eventForTwitchat(type.name()));
    }

    /**
     * A chat message's text without trailing whitespace: a notification without a call to action
     * leaves the default message's {@code {{NOTIFICATION_URL}}} empty after its space.
     */
    private static TwitchatPayload withoutTrailingSpace(TwitchatPayload payload) {
        if (!TwitchatPayloadRenderer.CHAT_MESSAGE.equals(payload.action())
                || !(payload.data().get("message") instanceof String message)) {
            return payload;
        }
        Map<String, Object> data = new LinkedHashMap<>(payload.data());
        data.put("message", message.stripTrailing());
        return new TwitchatPayload(payload.action(), data);
    }

    /** A chat message's data without any button nor {@code {{action:...}}} placeholder in its text. */
    private static Map<String, Object> privateOnly(Map<String, Object> data) {
        Map<String, Object> kept = new LinkedHashMap<>(data);
        if (kept.containsKey("actions")) {
            kept.put("actions", List.of());
        }
        if (kept.get("message") instanceof String message) {
            kept.put("message", ACTION_PLACEHOLDER.matcher(message).replaceAll(""));
        }
        return kept;
    }

    /** A chat message's text marked as a dry run's, once. */
    private static TwitchatPayload withDryRunPrefix(TwitchatPayload payload) {
        if (!TwitchatPayloadRenderer.CHAT_MESSAGE.equals(payload.action())
                || !(payload.data().get("message") instanceof String message)
                || message.startsWith(DRY_RUN_MARK)) {
            return payload;
        }
        Map<String, Object> data = new LinkedHashMap<>(payload.data());
        data.put("message", DRY_RUN_PREFIX + message);
        return new TwitchatPayload(payload.action(), data);
    }

    private static Map<String, String> testVariables(TwitchatNotificationEventType type) {
        return switch (type) {
            case RAIDED_BY_MEMBER -> TEST_RAID;
            case RAIDED_BY_EXTERNAL -> TEST_EXTERNAL_RAID;
            case NOTIFICATION -> TEST_NOTIFICATION;
            case TwitchatNotificationEventType.ACHIEVEMENT_UNLOCKED, TwitchatNotificationEventType.STAT_CHANGED,
                 TwitchatNotificationEventType.STAT_THRESHOLD_CROSSED, TwitchatNotificationEventType.MATCH_ENDED ->
                    TEST_GAME_EVENT;
            default -> TwitchatDefaultPayloads.LIVE.contains(type) ? TEST_LIVE_EVENT : TEST_GAMES;
        };
    }

    private static Map<String, String> games(String gameName, String previousGameName) {
        return Map.of("GAME_NAME", nullToEmpty(gameName), "PREVIOUS_GAME_NAME", nullToEmpty(previousGameName));
    }

    /**
     * Twitchat dispatches are a cosmetic side-channel, run on the EventSub listener thread and
     * the category-update path: a failure must never abort them. Same precedent as
     * {@code RedisEventPublisher.publish}.
     */
    private void safely(UserAccount user, String hook, Runnable body) {
        try {
            body.run();
        } catch (Exception e) {
            log.warn("Twitchat dispatch {} failed for user {}: {}", hook, user.getId(), e.getMessage(), e);
        }
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
