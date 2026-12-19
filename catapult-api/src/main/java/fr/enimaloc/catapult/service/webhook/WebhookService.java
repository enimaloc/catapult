package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.api.error.TemplateInvalidException;
import fr.enimaloc.catapult.common.template.Template;
import fr.enimaloc.catapult.common.template.TemplateProblem;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDeliveryDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhookSecretDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookUsageDto;
import fr.enimaloc.catapult.service.gameevents.GameEventRouteService;
import fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookDelivery;
import fr.enimaloc.catapult.domain.webhook.WebhookFormat;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEvent;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookDeliveryRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.premium.PremiumService;
import fr.enimaloc.catapult.service.premium.PremiumUiGate;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import fr.enimaloc.catapult.service.template.StreamVariables;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.time.Clock;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalInt;
import java.util.UUID;

/**
 * A member's webhooks: listed, created within their limit (free accounts: a few, premium: unlimited; only creating
 * is capped, a downgraded member keeps theirs), edited, deleted, tested. Every method requires experiment
 * {@value WebhookGate#EXPERIMENT_KEY}. The URL and the secret are stored encrypted and never returned, the secret
 * only once, when it is made.
 */
@Service
public class WebhookService {

    static final int NAME_MAX = 80;
    /** A member's Test button makes Catapult call a URL of theirs: once per member in this window, no more. */
    static final Duration TEST_INTERVAL = Duration.ofSeconds(10);
    /** The events a webhook can subscribe to: channel events only, game events are routed by their rules. */
    private static final List<String> EVENT_TYPES = Arrays.stream(OutboundEventType.values())
            .filter(type -> !type.gameEvent()).map(OutboundEventType::wireName).toList();

    /** The events a webhook can subscribe to, by their public name. */
    public static List<String> subscribableEventTypes() {
        return EVENT_TYPES;
    }

    private final WebhookRepository webhooks;
    private final WebhookDeliveryRepository deliveries;
    private final WebhookGate gate;
    private final PremiumService premium;
    private final PremiumUiGate premiumUi;
    private final WebhookUrlGuard urlGuard;
    private final TokenEncryptionService encryption;
    private final WebhookEnqueuer enqueuer;
    private final UserAccountRepository users;
    private final GameEventRouteService routes;
    private final StreamVariables streamVariables;
    private final Clock clock;

    @Autowired
    public WebhookService(WebhookRepository webhooks, WebhookDeliveryRepository deliveries, WebhookGate gate,
                          PremiumService premium, PremiumUiGate premiumUi, WebhookUrlGuard urlGuard,
                          TokenEncryptionService encryption, WebhookEnqueuer enqueuer, UserAccountRepository users,
                          GameEventRouteService routes, StreamVariables streamVariables) {
        this(webhooks, deliveries, gate, premium, premiumUi, urlGuard, encryption, enqueuer, users, routes,
                streamVariables, Clock.systemUTC());
    }

    WebhookService(WebhookRepository webhooks, WebhookDeliveryRepository deliveries, WebhookGate gate,
                   PremiumService premium, PremiumUiGate premiumUi, WebhookUrlGuard urlGuard,
                   TokenEncryptionService encryption, WebhookEnqueuer enqueuer, UserAccountRepository users,
                   GameEventRouteService routes, StreamVariables streamVariables, Clock clock) {
        this.webhooks = webhooks;
        this.deliveries = deliveries;
        this.gate = gate;
        this.premium = premium;
        this.premiumUi = premiumUi;
        this.urlGuard = urlGuard;
        this.encryption = encryption;
        this.enqueuer = enqueuer;
        this.users = users;
        this.routes = routes;
        this.streamVariables = streamVariables;
        this.clock = clock;
    }

    public WebhooksStateDto state(UserAccount user) {
        gate.requireEnabled(user);
        return buildState(user);
    }

    /** The state for the channel page: null outside the experiment (the section is hidden). */
    public WebhooksStateDto stateIfEnabled(UserAccount user) {
        return gate.enabled(user) ? buildState(user) : null;
    }

    private WebhooksStateDto buildState(UserAccount user) {
        boolean showPremium = premiumUi.isOpenFor(user);
        OptionalInt limit = premium.webhookLimit(user);
        List<WebhookDto> list = webhooks.findByUserOrderByCreatedAt(user).stream().map(this::toDto).toList();
        return new WebhooksStateDto(list, showPremium && limit.isPresent() ? limit.getAsInt() : null, showPremium,
                EVENT_TYPES);
    }

    /** In one transaction with the member's account locked, so that parallel creations cannot pass the limit. */
    @Transactional
    public WebhookCreatedDto create(UserAccount user, WebhookRequest request) {
        gate.requireEnabled(user);
        users.lockById(user.getId());
        OptionalInt limit = premium.webhookLimit(user);
        if (limit.isPresent() && webhooks.countByUser(user) >= limit.getAsInt()) {
            throw new ApiProblem(ErrorCode.LIMIT_REACHED, "At most " + limit.getAsInt() + " webhooks on a free account");
        }
        if (request.url() == null) {
            throw new ApiProblem(ErrorCode.WEBHOOK_URL_INVALID, "The URL is empty");
        }
        Webhook webhook = new Webhook();
        webhook.setUser(user);
        apply(webhook, request);
        String secret = WebhookSignature.newSecret();
        webhook.setSecretEnc(encryption.encrypt(secret));
        webhook.setEnabled(request.enabled() == null || request.enabled());
        Instant now = clock.instant();
        webhook.setCreatedAt(now);
        webhook.setUpdatedAt(now);
        return new WebhookCreatedDto(toDto(webhooks.save(webhook)), secret);
    }

    public WebhookDto update(UserAccount user, UUID id, WebhookRequest request) {
        gate.requireEnabled(user);
        Webhook webhook = owned(user, id);
        apply(webhook, request);
        if (request.enabled() != null) {
            if (request.enabled() && !webhook.isEnabled()) {
                webhook.setConsecutiveFailures(0);
                webhook.setDisabledReason(null);
            }
            webhook.setEnabled(request.enabled());
        }
        webhook.setUpdatedAt(clock.instant());
        return toDto(webhooks.save(webhook));
    }

    public void delete(UserAccount user, UUID id) {
        gate.requireEnabled(user);
        Webhook webhook = owned(user, id);
        List<WebhookUsageDto> usages = routes.usagesOf(webhook.getId()).stream()
                .map(usage -> new WebhookUsageDto(usage.scope().name(), usage.bindingId(), usage.gameName(),
                        usage.line().name(), usage.ruleLabel())).toList();
        if (!usages.isEmpty()) {
            throw new ApiProblem(ErrorCode.WEBHOOK_IN_USE, "The webhook is still used by game event cards",
                    Map.of("usages", usages));
        }
        webhooks.delete(webhook);
    }

    public WebhookSecretDto regenerateSecret(UserAccount user, UUID id) {
        gate.requireEnabled(user);
        Webhook webhook = owned(user, id);
        String secret = WebhookSignature.newSecret();
        webhook.setSecretEnc(encryption.encrypt(secret));
        webhook.setUpdatedAt(clock.instant());
        webhooks.save(webhook);
        return new WebhookSecretDto(secret);
    }

    /**
     * Queues a fake {@code request.event()} for the webhook, whatever its state and the member's dry run; one test
     * per member every {@link #TEST_INTERVAL}, checked with their account locked so parallel clicks cannot all pass.
     */
    @Transactional
    public void test(UserAccount user, UUID id, WebhookTestRequest request) {
        gate.requireEnabled(user);
        users.lockById(user.getId());
        Webhook webhook = owned(user, id);
        OutboundEventType type = OutboundEventType.fromWire(request == null ? null : request.event())
                .orElseThrow(() -> new ApiProblem(ErrorCode.INVALID, "Unknown event"));
        Instant now = clock.instant();
        if (deliveries.existsByWebhookUserAndTestTrueAndCreatedAtAfter(user, now.minus(TEST_INTERVAL))) {
            throw new ApiProblem(ErrorCode.TOO_MANY_REQUESTS, "One test every " + TEST_INTERVAL.toSeconds() + " seconds");
        }
        enqueuer.enqueue(webhook, new OutboundEvent(user, type, now, sample(type)), true);
    }

    public List<WebhookDeliveryDto> deliveries(UserAccount user, UUID id) {
        gate.requireEnabled(user);
        return deliveries.findTop50ByWebhookOrderByCreatedAtDesc(owned(user, id)).stream()
                .map(WebhookService::toDto).toList();
    }

    private Webhook owned(UserAccount user, UUID id) {
        return webhooks.findByIdAndUser(id, user)
                .orElseThrow(() -> new ApiProblem(ErrorCode.NOT_FOUND, "Unknown webhook"));
    }

    /** Validates {@code request} and copies it onto {@code webhook}; a null URL keeps the saved one. */
    private void apply(Webhook webhook, WebhookRequest request) {
        UserAccount user = webhook.getUser();
        String name = request.name() == null ? "" : request.name().strip();
        if (name.isEmpty() || name.length() > NAME_MAX) {
            throw new ApiProblem(ErrorCode.INVALID, "The name must hold 1 to " + NAME_MAX + " characters");
        }
        WebhookFormat format;
        try {
            format = WebhookFormat.valueOf(String.valueOf(request.format()).toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiProblem(ErrorCode.INVALID, "Unknown format");
        }
        String content = request.discordContent() == null || request.discordContent().isBlank()
                ? null : request.discordContent();
        if (content != null && format != WebhookFormat.DISCORD) {
            throw new ApiProblem(ErrorCode.INVALID, "Only a Discord webhook has its own message");
        }
        if (content != null && content.length() > WebhookBodies.DISCORD_CONTENT_MAX) {
            throw new ApiProblem(ErrorCode.INVALID, "The message is longer than " + WebhookBodies.DISCORD_CONTENT_MAX
                    + " characters");
        }
        String events = events(request.events());
        if (content != null) {
            checkDiscordContent(user, content, events);
        }
        if (request.url() != null) {
            URI uri = urlGuard.validate(request.url());
            webhook.setUrlEnc(encryption.encrypt(uri.toString()));
            webhook.setUrlHost(uri.getHost().toLowerCase(Locale.ROOT));
        }
        webhook.setName(name);
        webhook.setFormat(format);
        webhook.setDiscordContent(content);
        webhook.setEvents(events);
    }

    /**
     * Refuses a message using a variable no subscribed event has (the union of their scopes, {@code *} every
     * event, limited to the member's open experiments); a variable of only some of them renders empty for the rest.
     */
    private void checkDiscordContent(UserAccount user, String content, String events) {
        List<TemplateScope> scopes = WebhookBodies.subscribedScopes(events);
        TemplateScope scope = TemplateScope.union(scopes.toArray(TemplateScope[]::new))
                .forExperiments(streamVariables.openExperiments(user));
        List<TemplateProblem> problems = Template.check(content, scope);
        if (!problems.isEmpty()) {
            throw TemplateInvalidException.of(problems);
        }
    }

    private static String events(List<String> events) {
        if (events == null || events.isEmpty()) {
            throw new ApiProblem(ErrorCode.INVALID, "Pick at least one event");
        }
        if (events.contains(Webhook.ALL_EVENTS)) {
            if (events.size() > 1) {
                throw new ApiProblem(ErrorCode.INVALID, "Every event (*) goes alone");
            }
            return Webhook.ALL_EVENTS;
        }
        for (String event : events) {
            if (OutboundEventType.fromWire(event).isEmpty()) {
                throw new ApiProblem(ErrorCode.INVALID, "Unknown event: " + event);
            }
        }
        List<String> channelEvents = events.stream().distinct().filter(event -> !OutboundEventType.isGameEventWire(event))
                .toList();
        if (channelEvents.isEmpty()) {
            // game events are routed by their cards, so a request listing only those subscribes to nothing
            throw new ApiProblem(ErrorCode.INVALID, "Pick at least one event");
        }
        return String.join(",", channelEvents);
    }

    private WebhookDto toDto(Webhook webhook) {
        WebhookDelivery last = webhook.getId() == null ? null
                : deliveries.findFirstByWebhookOrderByCreatedAtDesc(webhook).orElse(null);
        List<String> events = Webhook.ALL_EVENTS.equals(webhook.getEvents())
                ? List.of(Webhook.ALL_EVENTS)
                : Arrays.stream(webhook.getEvents().split(",")).map(String::trim)
                .filter(event -> !event.isEmpty() && !OutboundEventType.isGameEventWire(event)).toList();
        return new WebhookDto(webhook.getId(), webhook.getName(), webhook.getUrlHost(), webhook.getFormat().name(),
                events, webhook.getDiscordContent(), webhook.isEnabled(), webhook.getDisabledReason(),
                webhook.getConsecutiveFailures(), last == null ? null : last.getCreatedAt(),
                last == null ? null : last.getStatus().name());
    }

    private static WebhookDeliveryDto toDto(WebhookDelivery delivery) {
        return new WebhookDeliveryDto(delivery.getId(), delivery.getEvent(), delivery.isTest(),
                delivery.getStatus().name(), delivery.getAttempts(), delivery.getLastStatusCode(),
                delivery.getLastError(), delivery.getDurationMs(), delivery.getCreatedAt(), delivery.getFinishedAt());
    }

    private static final OutboundData.GameRef SAMPLE_GAME = new OutboundData.GameRef("509658", "Jeu de test", null, null);
    private static final OutboundData.StatDelta SAMPLE_STAT = new OutboundData.StatDelta("elo", "Elo", "1990", "2010",
            new BigDecimal("1990"), new BigDecimal("2010"));

    /** What a test of {@code type} carries: the same sample values as a Twitchat test. */
    private static OutboundData sample(OutboundEventType type) {
        return switch (type) {
            case CATEGORY_CHANGED_BY_CATAPULT, CATEGORY_CHANGED_MANUALLY -> new OutboundData.CategoryChange(
                    new OutboundData.GameRef("509658", "Jeu de test", null, null),
                    new OutboundData.GameRef(null, "Ancien jeu", null, null));
            case RAIDED_BY_MEMBER -> new OutboundData.Raid("raideur_de_test", "Raideur de test", new SessionRecap(List.of(
                    new SessionRecap.Line("Factorio", "Factorio", Duration.ofMinutes(150)),
                    new SessionRecap.Line("Just Chatting", null, Duration.ofMinutes(60))), Duration.ofMinutes(210)));
            case STREAM_STARTED, BOT_ENABLED, BOT_DISABLED, NO_GAME_DETECTED -> new OutboundData.None();
            case ACHIEVEMENT_UNLOCKED -> new OutboundData.AchievementUnlocked(SAMPLE_GAME, "steam",
                    new OutboundData.AchievementInfo("TEST", "Succès de test", "Un succès pour essayer", null,
                            new BigDecimal("4.2"), 10, null));
            case STATS_CHANGED -> new OutboundData.StatChanged(SAMPLE_GAME, "faceit", SAMPLE_STAT);
            case STATS_THRESHOLD_CROSSED -> new OutboundData.ThresholdCrossed(SAMPLE_GAME, "faceit", SAMPLE_STAT,
                    new BigDecimal("2000"), "up");
            case MATCH_ENDED -> new OutboundData.MatchEnded(new OutboundData.GameRef("21779", "League of Legends", null,
                    null), "riot", "EUW1_TEST", "win", Instant.now(), 1800, "Victoire en 30 min",
                    Map.of("champion", "Ahri", "kda", "8/2/11", "lpDelta", 21));
            case KILL_SCORED, PLAYER_DIED, ASSIST_MADE, MULTIKILL_SCORED, KILLSTREAK_REACHED, ROUND_WON, ROUND_LOST,
                 MVP_EARNED, BOMB_PLANTED, BOMB_DEFUSED, BOMB_EXPLODED, CLUTCH_WON, OPENING_KILL, TEAMMATE_ACE,
                 MATCH_STARTED, HERO_LEVEL_UP, ITEM_PURCHASED, ROSHAN_KILLED, AEGIS_PICKED_UP, TIP_RECEIVED,
                 BUILDING_LOST, BUYBACK_USED -> new OutboundData.LiveGameEvent(SAMPLE_GAME, "gsi",
                    "Événement en direct de test", Map.of("score", "7-5"));
        };
    }
}
