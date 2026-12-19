package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.dto.gameevents.EventLineResetRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRouteRequest;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.DestinationDto;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.DestinationRef;
import fr.enimaloc.catapult.common.dto.gameevents.EventRoutesStateDto.EventLineDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.EventDestination;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.domain.gameevents.EventScope;
import fr.enimaloc.catapult.domain.gameevents.GameEventRule;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.gameevents.GameEventRuleRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookRepository;
import fr.enimaloc.catapult.service.gsi.GsiGame;
import fr.enimaloc.catapult.service.notification.TwitchatEventActionService;
import fr.enimaloc.catapult.service.notification.TwitchatWidgetSettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The "Events" panel of a game card and the member's default events card: what each line can send, where it goes
 * and the destinations to tick. A change answers the whole state again, a line's default having possibly moved.
 * Not transactional itself: a change is saved (and the member's lock released) before the state is read, which may
 * ask IGDB for the game's id.
 */
@Service
@RequiredArgsConstructor
public class GameEventRoutesPanel {

    private static final List<EventLineKind> FIXED = List.of(EventLineKind.MATCH_ENDED, EventLineKind.ACHIEVEMENTS,
            EventLineKind.NOTABLE_STATS);
    /** Every live line, the union of those of the games; the defaults list them all. */
    private static final List<EventLineKind> LIVE = Arrays.stream(EventLineKind.values())
            .filter(EventLineKind::live).toList();
    private static final String LIVE_GROUP = "live";
    private static final List<EventScope> DEFAULTS = List.of(EventScope.ALL_GAMES, EventScope.INCOMPLETE);

    private final GameEventRouteService routes;
    private final GameEventSources sources;
    private final GameBindingRepository bindings;
    private final GameEventRuleRepository rules;
    private final WebhookRepository webhooks;
    private final TwitchatWidgetSettingsService twitchat;
    private final TwitchatEventActionService twitchatActions;

    /** A card's lines: the fixed ones (available or not for its game), then its rules. */
    public EventRoutesStateDto card(UserAccount user, UUID bindingId) {
        return cardState(user, owned(user, bindingId));
    }

    public EventRoutesStateDto setOnCard(UserAccount user, UUID bindingId, EventRouteRequest request) {
        GameBinding binding = owned(user, bindingId);
        if (request.scope() != null && parse(EventScope.class, request.scope()) != EventScope.BINDING) {
            throw new ApiProblem(ErrorCode.INVALID, "A card's line has the BINDING scope");
        }
        routes.set(user, EventScope.BINDING, binding.getId(), parse(EventLineKind.class, request.kind()),
                request.ruleId(), parse(EventDestination.class, request.destination()), request.webhookId(),
                on(request));
        return cardState(user, binding);
    }

    public EventRoutesStateDto resetOnCard(UserAccount user, UUID bindingId, EventLineResetRequest request) {
        GameBinding binding = owned(user, bindingId);
        if (request.scope() != null && parse(EventScope.class, request.scope()) != EventScope.BINDING) {
            throw new ApiProblem(ErrorCode.INVALID, "A card's line has the BINDING scope");
        }
        routes.reset(user, EventScope.BINDING, binding.getId(), parse(EventLineKind.class, request.kind()));
        return cardState(user, binding);
    }

    /** The defaults: the fixed then the live lines of ALL_GAMES, then those of INCOMPLETE; no rule. */
    public EventRoutesStateDto defaults(UserAccount user) {
        List<Webhook> owned = webhooks.findByUserOrderByCreatedAt(user);
        TwitchatActions actions = new TwitchatActions(user);
        List<EventLineDto> lines = new ArrayList<>();
        for (EventScope scope : DEFAULTS) {
            for (EventLineKind kind : FIXED) {
                lines.add(fixedLine(user, scope, null, kind, true, owned, actions));
            }
            for (EventLineKind kind : LIVE) {
                lines.add(fixedLine(user, scope, null, kind, true, owned, actions));
            }
        }
        return new EventRoutesStateDto(destinations(user, owned), lines);
    }

    public EventRoutesStateDto setDefault(UserAccount user, EventRouteRequest request) {
        EventScope scope = defaultScope(request.scope());
        routes.set(user, scope, null, fixedKind(request.kind()), null,
                parse(EventDestination.class, request.destination()), request.webhookId(), on(request));
        return defaults(user);
    }

    public EventRoutesStateDto resetDefault(UserAccount user, EventLineResetRequest request) {
        routes.reset(user, defaultScope(request.scope()), null, fixedKind(request.kind()));
        return defaults(user);
    }

    private EventRoutesStateDto cardState(UserAccount user, GameBinding binding) {
        List<Webhook> owned = webhooks.findByUserOrderByCreatedAt(user);
        TwitchatActions actions = new TwitchatActions(user);
        Set<EventLineKind> available = EnumSet.noneOf(EventLineKind.class);
        available.addAll(sources.lines(sources.coverage(new DetectedGame(binding.getSourceId(),
                binding.getSourceType(), binding.getSourceName()))));
        // the live lines come from the game itself, whatever the admin chose for its sources
        Optional<GsiGame> live = GsiGame.of(binding.getSourceType(), binding.getSourceId());
        live.ifPresent(game -> available.add(EventLineKind.MATCH_ENDED));
        List<EventLineDto> lines = new ArrayList<>();
        for (EventLineKind kind : FIXED) {
            lines.add(fixedLine(user, EventScope.BINDING, binding, kind, available.contains(kind), owned, actions));
        }
        live.ifPresent(game -> game.lines().forEach(kind ->
                lines.add(fixedLine(user, EventScope.BINDING, binding, kind, true, owned, actions))));
        for (GameEventRule rule : rules.findByBindingOrderByCreatedAt(binding)) {
            TwitchatNotificationEventType type = rule.getThreshold() == null
                    ? TwitchatNotificationEventType.STAT_CHANGED : TwitchatNotificationEventType.STAT_THRESHOLD_CROSSED;
            lines.add(new EventLineDto(EventScope.BINDING.name(), EventLineKind.RULE.name(), rule.getId(),
                    GameEventRouteService.ruleLabel(rule), true, true, List.of(),
                    refs(routes.resolveRule(rule.getId()), owned), actions.enabled(type), null));
        }
        return new EventRoutesStateDto(destinations(user, owned), lines, live.map(GsiGame::slug).orElse(null));
    }

    private EventLineDto fixedLine(UserAccount user, EventScope scope, GameBinding binding, EventLineKind kind,
                                   boolean available, List<Webhook> owned, TwitchatActions actions) {
        Optional<Targets> own = routes.own(user, scope, binding, kind);
        return new EventLineDto(scope.name(), kind.name(), null, null, available, own.isPresent(),
                refs(routes.inherited(user, scope, binding, kind), owned), refs(own.orElse(Targets.NONE), owned),
                actions.enabled(twitchatType(kind)), kind.live() ? LIVE_GROUP : null);
    }

    /** Twitchat first (enabled while the widget is on), then the member's webhooks in their order. */
    private List<DestinationDto> destinations(UserAccount user, List<Webhook> owned) {
        List<DestinationDto> destinations = new ArrayList<>();
        destinations.add(new DestinationDto(EventDestination.TWITCHAT.name(), null, "Twitchat",
                twitchat.isEnabled(user)));
        owned.forEach(webhook -> destinations.add(new DestinationDto(EventDestination.WEBHOOK.name(),
                webhook.getId(), webhook.getName(), webhook.isEnabled())));
        return destinations;
    }

    /** Twitchat first, then the webhooks in the member's order (one routed is always theirs). */
    private static List<DestinationRef> refs(Targets targets, List<Webhook> owned) {
        List<DestinationRef> refs = new ArrayList<>();
        if (targets.twitchat()) {
            refs.add(new DestinationRef(EventDestination.TWITCHAT.name(), null));
        }
        owned.stream().map(Webhook::getId).filter(targets.webhookIds()::contains)
                .forEach(id -> refs.add(new DestinationRef(EventDestination.WEBHOOK.name(), id)));
        return refs;
    }

    private static TwitchatNotificationEventType twitchatType(EventLineKind kind) {
        return switch (kind) {
            case MATCH_ENDED -> TwitchatNotificationEventType.MATCH_ENDED;
            case ACHIEVEMENTS -> TwitchatNotificationEventType.ACHIEVEMENT_UNLOCKED;
            case NOTABLE_STATS -> TwitchatNotificationEventType.STAT_CHANGED;
            case RULE -> throw new IllegalArgumentException("A rule's type depends on its threshold");
            default -> {
                if (!kind.live()) {
                    throw new IllegalArgumentException("No Twitchat type for " + kind);
                }
                // a live line is named after its type
                yield TwitchatNotificationEventType.valueOf(kind.name());
            }
        };
    }

    private GameBinding owned(UserAccount user, UUID bindingId) {
        return bindings.findByIdAndUser(bindingId, user)
                .orElseThrow(() -> new ApiProblem(ErrorCode.NOT_FOUND, "Unknown game"));
    }

    private static EventScope defaultScope(String value) {
        EventScope scope = parse(EventScope.class, value);
        if (!DEFAULTS.contains(scope)) {
            throw new ApiProblem(ErrorCode.INVALID, "A default line has the ALL_GAMES or INCOMPLETE scope");
        }
        return scope;
    }

    private static EventLineKind fixedKind(String value) {
        EventLineKind kind = parse(EventLineKind.class, value);
        if (kind == EventLineKind.RULE) {
            throw new ApiProblem(ErrorCode.INVALID, "The defaults have no rule");
        }
        return kind;
    }

    private static boolean on(EventRouteRequest request) {
        if (request.on() == null) {
            throw new ApiProblem(ErrorCode.INVALID, "Ticked or not");
        }
        return request.on();
    }

    private static <E extends Enum<E>> E parse(Class<E> type, String value) {
        if (value == null) {
            throw new ApiProblem(ErrorCode.INVALID, "Missing " + type.getSimpleName());
        }
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw new ApiProblem(ErrorCode.INVALID, "Unknown " + type.getSimpleName());
        }
    }

    /** Whether the member has an enabled Twitchat action per event type, each asked once. */
    private final class TwitchatActions {
        private final UserAccount user;
        private final Map<TwitchatNotificationEventType, Boolean> known =
                new EnumMap<>(TwitchatNotificationEventType.class);

        TwitchatActions(UserAccount user) {
            this.user = user;
        }

        boolean enabled(TwitchatNotificationEventType type) {
            return known.computeIfAbsent(type, key -> !twitchatActions.enabledActions(user, key).isEmpty());
        }
    }
}
