package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.EventDestination;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.domain.gameevents.EventScope;
import fr.enimaloc.catapult.domain.gameevents.GameEventLine;
import fr.enimaloc.catapult.domain.gameevents.GameEventRoute;
import fr.enimaloc.catapult.domain.gameevents.GameEventRule;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.gameevents.GameEventLineRepository;
import fr.enimaloc.catapult.repository.gameevents.GameEventRouteRepository;
import fr.enimaloc.catapult.repository.gameevents.GameEventRuleRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookRepository;
import fr.enimaloc.catapult.service.notification.TwitchatWidgetSettingsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Where the game events of a member go. A line (one kind of event in one scope) that exists is customized: its
 * routes are exactly its destinations, none included. One that does not exist follows the default of its scope:
 * the parent card's line (a variant), the INCOMPLETE block for an incomplete game, then ALL_GAMES. Nothing is
 * ever sent without a route.
 */
@Service
public class GameEventRouteService {

    /** Where a line is used, for the member to see what a webhook is routed to. */
    public record RouteUsage(EventScope scope, UUID bindingId, String gameName, EventLineKind line,
                             String ruleLabel) {
    }

    private final GameEventLineRepository lines;
    private final GameEventRouteRepository routes;
    private final GameEventRuleRepository rules;
    private final GameBindingRepository bindings;
    private final WebhookRepository webhooks;
    private final UserAccountRepository users;
    private final TwitchatWidgetSettingsService twitchat;
    private final Clock clock;

    @Autowired
    public GameEventRouteService(GameEventLineRepository lines, GameEventRouteRepository routes,
                                 GameEventRuleRepository rules, GameBindingRepository bindings,
                                 WebhookRepository webhooks, UserAccountRepository users,
                                 TwitchatWidgetSettingsService twitchat) {
        this(lines, routes, rules, bindings, webhooks, users, twitchat, Clock.systemUTC());
    }

    GameEventRouteService(GameEventLineRepository lines, GameEventRouteRepository routes,
                          GameEventRuleRepository rules, GameBindingRepository bindings, WebhookRepository webhooks,
                          UserAccountRepository users, TwitchatWidgetSettingsService twitchat, Clock clock) {
        this.lines = lines;
        this.routes = routes;
        this.rules = rules;
        this.bindings = bindings;
        this.webhooks = webhooks;
        this.users = users;
        this.twitchat = twitchat;
        this.clock = clock;
    }

    /**
     * The destinations of a fixed kind of event: the card's own line, else its parent card's (a variant), else the
     * INCOMPLETE block when {@code incomplete} and customized, else ALL_GAMES, else nowhere.
     */
    @Transactional(readOnly = true)
    public Targets resolve(UserAccount user, GameBinding binding, GameBinding parent, boolean incomplete,
                           EventLineKind kind) {
        requireFixed(kind);
        for (GameBinding card : new GameBinding[]{binding, parent}) {
            if (card == null) {
                continue;
            }
            Optional<GameEventLine> own = lines.findByUserAndScopeAndBindingAndKind(user, EventScope.BINDING, card,
                    kind);
            if (own.isPresent()) {
                return targets(own.get());
            }
        }
        if (incomplete) {
            Optional<GameEventLine> block = lines.findByUserAndScopeAndBindingIsNullAndKind(user,
                    EventScope.INCOMPLETE, kind);
            if (block.isPresent()) {
                return targets(block.get());
            }
        }
        return lines.findByUserAndScopeAndBindingIsNullAndKind(user, EventScope.ALL_GAMES, kind)
                .map(this::targets).orElse(Targets.NONE);
    }

    /** The destinations of one rule: its own line, which has no default. */
    @Transactional(readOnly = true)
    public Targets resolveRule(UUID ruleId) {
        return rules.findById(ruleId).flatMap(lines::findByRule).map(this::targets).orElse(Targets.NONE);
    }

    /**
     * The own destinations of a fixed line ({@code binding} for a BINDING line, null for a default) when it is
     * customized, none included; empty when it follows its default.
     */
    @Transactional(readOnly = true)
    public Optional<Targets> own(UserAccount user, EventScope scope, GameBinding binding, EventLineKind kind) {
        requireFixed(kind);
        return fixedLine(user, scope, binding, kind).map(this::targets);
    }

    /**
     * What a fixed line follows while it is not customized: for a card its parent card's line (a variant), the
     * INCOMPLETE block (an incomplete game) then ALL_GAMES; for INCOMPLETE the ALL_GAMES line; nothing for ALL_GAMES.
     */
    @Transactional(readOnly = true)
    public Targets inherited(UserAccount user, EventScope scope, GameBinding binding, EventLineKind kind) {
        requireFixed(kind);
        return switch (scope) {
            case ALL_GAMES -> Targets.NONE;
            case INCOMPLETE -> resolve(user, null, null, false, kind);
            case BINDING -> resolve(user, null, parentOf(user, binding),
                    binding.getStatus() == GameBinding.Status.INCOMPLETE, kind);
        };
    }

    /** Whether any line of the member goes to an enabled webhook, or to Twitchat when theirs is on. */
    @Transactional(readOnly = true)
    public boolean hasAnyRoute(UserAccount user) {
        return routes.existsByLineUserAndDestinationAndWebhookEnabledTrue(user, EventDestination.WEBHOOK)
                || routes.existsByLineUserAndDestination(user, EventDestination.TWITCHAT)
                && twitchat.isEnabled(user);
    }

    /** Where {@code webhookId} is routed, cards first. */
    @Transactional(readOnly = true)
    public List<RouteUsage> usagesOf(UUID webhookId) {
        return routes.findByWebhookId(webhookId).stream().map(GameEventRoute::getLine)
                .map(line -> new RouteUsage(line.getScope(),
                        line.getBinding() == null ? null : line.getBinding().getId(),
                        line.getBinding() == null ? null : line.getBinding().getSourceName(), line.getKind(),
                        line.getRule() == null ? null : ruleLabel(line.getRule())))
                .sorted(Comparator.comparing(RouteUsage::scope)
                        .thenComparing(usage -> usage.gameName() == null ? "" : usage.gameName())
                        .thenComparing(RouteUsage::line))
                .toList();
    }

    /**
     * Ticks or unticks one destination of a line. The first change of a line that follows its default customizes
     * it, starting from the destinations it resolved to. A rule's line (created with the rule) is the exception:
     * it has no default, and is ticked from its own card only ({@code bindingId}).
     */
    @Transactional
    public void set(UserAccount user, EventScope scope, UUID bindingId, EventLineKind kind, UUID ruleId,
                    EventDestination dest, UUID webhookId, boolean on) {
        requireScope(scope, bindingId, kind);
        if (dest == null || dest == EventDestination.WEBHOOK && webhookId == null) {
            throw new ApiProblem(ErrorCode.INVALID, "A destination, with its webhook for a webhook");
        }
        Webhook webhook = null;
        if (dest == EventDestination.WEBHOOK) {
            webhook = webhooks.findByIdAndUser(webhookId, user)
                    .orElseThrow(() -> new ApiProblem(ErrorCode.NOT_FOUND, "Unknown webhook"));
        }
        users.lockById(user.getId());
        GameEventLine line;
        if (kind == EventLineKind.RULE) {
            GameEventRule rule = ruleId == null ? null : rules.findById(ruleId).orElse(null);
            if (rule == null || !rule.getBinding().getUser().getId().equals(user.getId())
                    || !rule.getBinding().getId().equals(bindingId)) {
                throw new ApiProblem(ErrorCode.NOT_FOUND, "Unknown rule");
            }
            line = lines.findByRule(rule).orElseGet(() -> newLine(user, EventScope.BINDING, rule.getBinding(), kind,
                    rule));
        } else {
            GameBinding binding = scope == EventScope.BINDING ? card(user, bindingId) : null;
            line = fixedLine(user, scope, binding, kind).orElseGet(() -> {
                GameEventLine created = newLine(user, scope, binding, kind, null);
                copyDefault(user, scope, binding, kind, created);
                return created;
            });
        }
        List<GameEventRoute> existing = routes.findByLine(line);
        UUID wanted = webhook == null ? null : webhook.getId();
        Optional<GameEventRoute> current = existing.stream().filter(route -> route.getDestination() == dest
                && java.util.Objects.equals(route.getWebhook() == null ? null : route.getWebhook().getId(), wanted))
                .findFirst();
        if (on && current.isEmpty()) {
            routes.save(route(line, dest, webhook));
        } else if (!on && current.isPresent()) {
            routes.delete(current.get());
        }
    }

    /** Back to the default: deletes the fixed line and its routes. */
    @Transactional
    public void reset(UserAccount user, EventScope scope, UUID bindingId, EventLineKind kind) {
        requireScope(scope, bindingId, kind);
        requireFixed(kind);
        GameBinding binding = scope == EventScope.BINDING ? card(user, bindingId) : null;
        fixedLine(user, scope, binding, kind).ifPresent(line -> {
            routes.deleteByLine(line);
            lines.delete(line);
        });
    }

    /** A rule's line, created with the rule: nowhere until its destinations are ticked. */
    @Transactional
    public void createRuleLine(GameEventRule rule) {
        if (lines.findByRule(rule).isEmpty()) {
            newLine(rule.getBinding().getUser(), EventScope.BINDING, rule.getBinding(), EventLineKind.RULE, rule);
        }
    }

    private Optional<GameEventLine> fixedLine(UserAccount user, EventScope scope, GameBinding binding,
                                              EventLineKind kind) {
        return binding == null ? lines.findByUserAndScopeAndBindingIsNullAndKind(user, scope, kind)
                : lines.findByUserAndScopeAndBindingAndKind(user, scope, binding, kind);
    }

    /** What the line would resolve to without being customized, copied onto it. */
    private void copyDefault(UserAccount user, EventScope scope, GameBinding binding, EventLineKind kind,
                             GameEventLine line) {
        Targets inherited = inherited(user, scope, binding, kind);
        if (inherited.twitchat()) {
            routes.save(route(line, EventDestination.TWITCHAT, null));
        }
        webhooks.findAllById(inherited.webhookIds())
                .forEach(webhook -> routes.save(route(line, EventDestination.WEBHOOK, webhook)));
    }

    private GameBinding parentOf(UserAccount user, GameBinding binding) {
        String parentId = binding.parentSourceId();
        return parentId == null ? null
                : bindings.findByUserAndSourceIdAndSourceType(user, parentId, binding.getSourceType()).orElse(null);
    }

    private GameEventLine newLine(UserAccount user, EventScope scope, GameBinding binding, EventLineKind kind,
                                  GameEventRule rule) {
        GameEventLine line = new GameEventLine();
        line.setUser(user);
        line.setScope(scope);
        line.setBinding(binding);
        line.setKind(kind);
        line.setRule(rule);
        line.setCreatedAt(clock.instant());
        return lines.save(line);
    }

    private GameEventRoute route(GameEventLine line, EventDestination dest, Webhook webhook) {
        GameEventRoute route = new GameEventRoute();
        route.setLine(line);
        route.setDestination(dest);
        route.setWebhook(webhook);
        route.setCreatedAt(clock.instant());
        return route;
    }

    private Targets targets(GameEventLine line) {
        Set<UUID> webhookIds = new HashSet<>();
        boolean toTwitchat = false;
        for (GameEventRoute route : routes.findByLine(line)) {
            if (route.getDestination() == EventDestination.TWITCHAT) {
                toTwitchat = true;
            } else if (route.getWebhook() != null) {
                webhookIds.add(route.getWebhook().getId());
            }
        }
        return new Targets(webhookIds, toTwitchat);
    }

    private GameBinding card(UserAccount user, UUID bindingId) {
        return (bindingId == null ? Optional.<GameBinding>empty() : bindings.findByIdAndUser(bindingId, user))
                .orElseThrow(() -> new ApiProblem(ErrorCode.NOT_FOUND, "Unknown game"));
    }

    private static void requireFixed(EventLineKind kind) {
        if (kind == EventLineKind.RULE) {
            throw new ApiProblem(ErrorCode.INVALID, "A rule has its own line");
        }
    }

    /**
     * A card line names its card, a default none; a rule belongs to a card. Checked first: a default line would
     * otherwise be saved without a scope, or a card's id silently dropped.
     */
    private static void requireScope(EventScope scope, UUID bindingId, EventLineKind kind) {
        if (scope == null || kind == null) {
            throw new ApiProblem(ErrorCode.INVALID, "A line needs its scope and its kind");
        }
        if ((scope == EventScope.BINDING) != (bindingId != null)) {
            throw new ApiProblem(ErrorCode.INVALID, "A card line names its card, a default line none");
        }
        if (kind == EventLineKind.RULE && scope != EventScope.BINDING) {
            throw new ApiProblem(ErrorCode.INVALID, "A rule belongs to a card");
        }
    }

    /** A rule as the member reads it: its stat's name, then its threshold ("Elo >= 2000"). */
    public static String ruleLabel(GameEventRule rule) {
        String name = ProviderKey.fromWire(rule.getProvider())
                .map(provider -> NotableStats.name(provider, rule.getStatKey())).orElse(rule.getStatKey());
        return rule.getThreshold() == null ? name
                : name + " " + ("UP".equals(rule.getDirection()) ? ">=" : "<=") + " "
                + rule.getThreshold().stripTrailingZeros().toPlainString();
    }
}
