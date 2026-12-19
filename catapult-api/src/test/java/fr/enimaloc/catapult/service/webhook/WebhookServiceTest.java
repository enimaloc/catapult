package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.dto.webhook.WebhookCreatedDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookDto;
import fr.enimaloc.catapult.common.dto.webhook.WebhookRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhookTestRequest;
import fr.enimaloc.catapult.common.dto.webhook.WebhooksStateDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.common.dto.webhook.WebhookUsageDto;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.domain.gameevents.EventScope;
import fr.enimaloc.catapult.service.gameevents.GameEventRouteService;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookFormat;
import fr.enimaloc.catapult.event.outbound.OutboundEvent;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.repository.webhook.WebhookDeliveryRepository;
import fr.enimaloc.catapult.repository.webhook.WebhookRepository;
import fr.enimaloc.catapult.security.TokenEncryptionService;
import fr.enimaloc.catapult.service.premium.PremiumService;
import fr.enimaloc.catapult.service.premium.PremiumUiGate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebhookServiceTest {

    private static final Instant NOW = Instant.parse("2026-11-30T20:15:00Z");
    private static final String URL = "https://discord.com/api/webhooks/1/abc";

    @Mock WebhookRepository webhooks;
    @Mock WebhookDeliveryRepository deliveries;
    @Mock WebhookGate gate;
    @Mock PremiumService premium;
    @Mock PremiumUiGate premiumUi;
    @Mock WebhookUrlGuard urlGuard;
    @Mock TokenEncryptionService encryption;
    @Mock WebhookEnqueuer enqueuer;
    @Mock fr.enimaloc.catapult.repository.account.UserAccountRepository users;
    @Mock GameEventRouteService routes;
    @Mock fr.enimaloc.catapult.service.template.StreamVariables streamVariables;

    WebhookService service;
    UserAccount user;

    @BeforeEach
    void setUp() {
        service = new WebhookService(webhooks, deliveries, gate, premium, premiumUi, urlGuard, encryption, enqueuer,
                users, routes, streamVariables, Clock.fixed(NOW, ZoneOffset.UTC));
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setTwitchUsername("streamer");
        lenient().when(gate.enabled(user)).thenReturn(true);
        lenient().when(premium.webhookLimit(user)).thenReturn(OptionalInt.of(2));
        lenient().when(urlGuard.validate(anyString())).thenAnswer(invocation -> URI.create(invocation.getArgument(0)));
        lenient().when(encryption.encrypt(anyString())).thenAnswer(invocation -> "enc:" + invocation.getArgument(0));
        lenient().when(webhooks.save(any())).thenAnswer(invocation -> {
            Webhook webhook = invocation.getArgument(0);
            if (webhook.getId() == null) {
                webhook.setId(UUID.randomUUID());
            }
            return webhook;
        });
        lenient().doThrow(new ApiProblem(ErrorCode.FEATURE_DISABLED, "Feature not enabled"))
                .when(gate).requireEnabled(any());
        lenient().doAnswer(invocation -> null).when(gate).requireEnabled(user);
    }

    private static WebhookRequest request(String url) {
        return new WebhookRequest("Discord", url, "DISCORD", List.of("*"), "On passe sur {{GAME_NAME}}", true);
    }

    private Webhook stored(String name) {
        Webhook webhook = new Webhook();
        webhook.setId(UUID.randomUUID());
        webhook.setUser(user);
        webhook.setName(name);
        webhook.setUrlEnc("enc:" + URL);
        webhook.setUrlHost("discord.com");
        webhook.setFormat(WebhookFormat.DISCORD);
        webhook.setSecretEnc("enc:whsec_old");
        webhook.setEvents("*");
        webhook.setEnabled(true);
        webhook.setCreatedAt(NOW);
        webhook.setUpdatedAt(NOW);
        when(webhooks.findByIdAndUser(webhook.getId(), user)).thenReturn(Optional.of(webhook));
        return webhook;
    }

    @Test
    void createReturnsSecretOnceAndDtoHidesUrl() {
        WebhookCreatedDto created = service.create(user, request(URL));

        assertThat(created.secret()).startsWith("whsec_");
        WebhookDto dto = created.webhook();
        assertThat(dto.urlHost()).isEqualTo("discord.com");
        assertThat(dto.format()).isEqualTo("DISCORD");
        assertThat(dto.events()).containsExactly("*");
        assertThat(dto.enabled()).isTrue();
        ArgumentCaptor<Webhook> saved = ArgumentCaptor.forClass(Webhook.class);
        verify(webhooks).save(saved.capture());
        assertThat(saved.getValue().getUrlEnc()).isEqualTo("enc:" + URL);
        assertThat(saved.getValue().getSecretEnc()).isEqualTo("enc:" + created.secret());
        assertThat(saved.getValue().getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void createThirdOnFreeAccountIsRefused() {
        when(webhooks.countByUser(user)).thenReturn(2L);

        assertThatThrownBy(() -> service.create(user, request(URL)))
                .isInstanceOfSatisfying(ApiProblem.class, p -> assertThat(p.code()).isEqualTo(ErrorCode.LIMIT_REACHED));
        verify(webhooks, never()).save(any());
    }

    @Test
    void premiumHasNoLimit() {
        when(premium.webhookLimit(user)).thenReturn(OptionalInt.empty());
        lenient().when(webhooks.countByUser(user)).thenReturn(40L);

        assertThat(service.create(user, request(URL)).webhook()).isNotNull();
    }

    @Test
    void downgradeKeepsExistingWebhooks() {
        Webhook webhook = stored("Third");
        lenient().when(webhooks.countByUser(user)).thenReturn(3L);

        WebhookDto dto = service.update(user, webhook.getId(),
                new WebhookRequest("Renamed", null, "DISCORD", List.of("*"), null, true));

        assertThat(dto.name()).isEqualTo("Renamed");
    }

    @Test
    void updateWithoutUrlKeepsIt() {
        Webhook webhook = stored("Discord");

        service.update(user, webhook.getId(), new WebhookRequest("Discord", null, "DISCORD",
                List.of("stream.started"), null, true));

        assertThat(webhook.getUrlEnc()).isEqualTo("enc:" + URL);
        assertThat(webhook.getEvents()).isEqualTo("stream.started");
        verify(urlGuard, never()).validate(anyString());
    }

    @Test
    void updateWithAUrlReplacesItAndItsHost() {
        Webhook webhook = stored("Discord");

        service.update(user, webhook.getId(), request("https://hooks.example.com/x"));

        assertThat(webhook.getUrlEnc()).isEqualTo("enc:https://hooks.example.com/x");
        assertThat(webhook.getUrlHost()).isEqualTo("hooks.example.com");
    }

    @Test
    void reenableResetsFailures() {
        Webhook webhook = stored("Discord");
        webhook.setEnabled(false);
        webhook.setConsecutiveFailures(20);
        webhook.setDisabledReason(Webhook.DISABLED_FAILURES);

        WebhookDto dto = service.update(user, webhook.getId(),
                new WebhookRequest("Discord", null, "DISCORD", List.of("*"), null, true));

        assertThat(dto.enabled()).isTrue();
        assertThat(dto.consecutiveFailures()).isZero();
        assertThat(dto.disabledReason()).isNull();
    }

    @Test
    void unknownEventRejected() {
        assertThatThrownBy(() -> service.create(user,
                new WebhookRequest("x", URL, "GENERIC", List.of("stream.started", "nope"), null, true)))
                .isInstanceOfSatisfying(ApiProblem.class, p -> assertThat(p.code()).isEqualTo(ErrorCode.INVALID));
    }

    @Test
    void starMixedWithEventsRejected() {
        assertThatThrownBy(() -> service.create(user,
                new WebhookRequest("x", URL, "GENERIC", List.of("*", "stream.started"), null, true)))
                .isInstanceOf(ApiProblem.class);
    }

    @Test
    void invalidNameFormatOrContentRejected() {
        assertThatThrownBy(() -> service.create(user, new WebhookRequest(" ", URL, "GENERIC", List.of("*"), null, true)))
                .isInstanceOf(ApiProblem.class);
        assertThatThrownBy(() -> service.create(user, new WebhookRequest("x".repeat(81), URL, "GENERIC", List.of("*"),
                null, true))).isInstanceOf(ApiProblem.class);
        assertThatThrownBy(() -> service.create(user, new WebhookRequest("x", URL, "SLACK", List.of("*"), null, true)))
                .isInstanceOf(ApiProblem.class);
        assertThatThrownBy(() -> service.create(user, new WebhookRequest("x", URL, "GENERIC", List.of("*"), "hello",
                true))).isInstanceOf(ApiProblem.class);
        assertThatThrownBy(() -> service.create(user, new WebhookRequest("x", URL, "DISCORD", List.of("*"),
                "x".repeat(2001), true))).isInstanceOf(ApiProblem.class);
        assertThatThrownBy(() -> service.create(user, new WebhookRequest("x", null, "DISCORD", List.of("*"), null,
                true))).isInstanceOf(ApiProblem.class);
    }

    @Test
    void closedExperimentRejected() {
        UserAccount outsider = new UserAccount();
        outsider.setId(UUID.randomUUID());

        assertThatThrownBy(() -> service.state(outsider))
                .isInstanceOfSatisfying(ApiProblem.class, p -> assertThat(p.code()).isEqualTo(ErrorCode.FEATURE_DISABLED));
        assertThat(service.stateIfEnabled(outsider)).isNull();
    }

    @Test
    void otherMembersWebhookIsNotFound() {
        UUID someoneElses = UUID.randomUUID();
        when(webhooks.findByIdAndUser(someoneElses, user)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.delete(user, someoneElses))
                .isInstanceOfSatisfying(ApiProblem.class, p -> assertThat(p.code()).isEqualTo(ErrorCode.NOT_FOUND));
    }

    @Test
    void stateShowsLimitOnlyWithPremiumUi() {
        when(webhooks.findByUserOrderByCreatedAt(user)).thenReturn(List.of());
        when(premiumUi.isOpenFor(user)).thenReturn(false);
        WebhooksStateDto hidden = service.state(user);
        assertThat(hidden.limit()).isNull();
        assertThat(hidden.premiumUi()).isFalse();
        assertThat(hidden.eventTypes()).hasSize(7).contains("stream.started").doesNotContain("achievement.unlocked");

        when(premiumUi.isOpenFor(user)).thenReturn(true);
        assertThat(service.state(user).limit()).isEqualTo(2);
    }

    @Test
    void regenerateSecretReplacesIt() {
        Webhook webhook = stored("Discord");

        String secret = service.regenerateSecret(user, webhook.getId()).secret();

        assertThat(webhook.getSecretEnc()).isEqualTo("enc:" + secret);
    }

    @Test
    void testEnqueuesEvenWhenDisabled() {
        Webhook webhook = stored("Discord");
        webhook.setEnabled(false);

        service.test(user, webhook.getId(), new WebhookTestRequest("raid.received_from_member"));

        ArgumentCaptor<OutboundEvent> event = ArgumentCaptor.forClass(OutboundEvent.class);
        verify(enqueuer).enqueue(eq(webhook), event.capture(), eq(true));
        assertThat(event.getValue().type()).isEqualTo(OutboundEventType.RAIDED_BY_MEMBER);
        assertThat(event.getValue().user()).isSameAs(user);
    }

    @Test
    void testOfAnUnknownEventRejected() {
        Webhook webhook = stored("Discord");
        assertThatThrownBy(() -> service.test(user, webhook.getId(), new WebhookTestRequest("nope")))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void deletingAWebhookUsedByACardIsRefusedWithItsUsages() {
        Webhook webhook = stored("Discord");
        UUID binding = UUID.randomUUID();
        when(routes.usagesOf(webhook.getId())).thenReturn(List.of(
                new GameEventRouteService.RouteUsage(EventScope.BINDING, binding, "League of Legends",
                        EventLineKind.MATCH_ENDED, null),
                new GameEventRouteService.RouteUsage(EventScope.ALL_GAMES, null, null,
                        EventLineKind.ACHIEVEMENTS, null)));

        assertThatThrownBy(() -> service.delete(user, webhook.getId())).isInstanceOfSatisfying(ApiProblem.class, p -> {
            assertThat(p.code()).isEqualTo(ErrorCode.WEBHOOK_IN_USE);
            assertThat(p.getStatusCode().value()).isEqualTo(409);
            assertThat(p.getBody().getProperties().get("usages")).isEqualTo(List.of(
                    new WebhookUsageDto("BINDING", binding, "League of Legends", "MATCH_ENDED", null),
                    new WebhookUsageDto("ALL_GAMES", null, null, "ACHIEVEMENTS", null)));
        });
        verify(webhooks, never()).delete(any());
    }

    @Test
    void deletingAnUnusedWebhookStillWorks() {
        Webhook webhook = stored("Discord");
        when(routes.usagesOf(webhook.getId())).thenReturn(List.of());

        service.delete(user, webhook.getId());

        verify(webhooks).delete(webhook);
    }

    @Test
    void aRequestListingOnlyGameEventsIsRejectedLikeAnEmptyOne() {
        assertThatThrownBy(() -> service.create(user,
                new WebhookRequest("x", URL, "GENERIC", List.of("stats.changed", "achievement.unlocked"), null, true)))
                .isInstanceOfSatisfying(ApiProblem.class, p -> assertThat(p.code()).isEqualTo(ErrorCode.INVALID));
    }

    @Test
    void deleteRemovesIt() {
        Webhook webhook = stored("Discord");
        when(routes.usagesOf(webhook.getId())).thenReturn(List.of());
        service.delete(user, webhook.getId());
        verify(webhooks).delete(webhook);
    }

    @Test
    void createLocksTheMemberBeforeCounting() {
        service.create(user, request(URL));

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(users, webhooks);
        order.verify(users).lockById(user.getId());
        order.verify(webhooks).countByUser(user);
        order.verify(webhooks).save(any());
    }

    @Test
    void aSecondTestWithinTenSecondsIsRefused() {
        Webhook webhook = stored("Discord");
        when(deliveries.existsByWebhookUserAndTestTrueAndCreatedAtAfter(user, NOW.minusSeconds(10))).thenReturn(true);

        assertThatThrownBy(() -> service.test(user, webhook.getId(), new WebhookTestRequest("stream.started")))
                .isInstanceOfSatisfying(ApiProblem.class,
                        p -> assertThat(p.code()).isEqualTo(ErrorCode.TOO_MANY_REQUESTS));
        verify(enqueuer, never()).enqueue(any(), any(), any(boolean.class));
    }

    @Test
    void testLocksTheMemberBeforeCheckingTheirLastTest() {
        Webhook webhook = stored("Discord");

        service.test(user, webhook.getId(), new WebhookTestRequest("stream.started"));

        org.mockito.InOrder order = org.mockito.Mockito.inOrder(users, deliveries, enqueuer);
        order.verify(users).lockById(user.getId());
        order.verify(deliveries).existsByWebhookUserAndTestTrueAndCreatedAtAfter(user, NOW.minusSeconds(10));
        order.verify(enqueuer).enqueue(eq(webhook), any(), eq(true));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"achievement.unlocked", "stats.changed",
            "stats.threshold_crossed"})
    void sampleCoversNewEvents(String wire) {
        Webhook webhook = stored("Discord");

        service.test(user, webhook.getId(), new WebhookTestRequest(wire));

        ArgumentCaptor<OutboundEvent> event = ArgumentCaptor.forClass(OutboundEvent.class);
        verify(enqueuer).enqueue(eq(webhook), event.capture(), eq(true));
        assertThat(event.getValue().type().wireName()).isEqualTo(wire);
        assertThat(new WebhookBodies(streamVariables).render(webhook, event.getValue(), UUID.randomUUID(), true)).isNotBlank();
    }

    @Test
    void savingAWebhookDropsGameEventNamesFromItsSubscription() {
        WebhookCreatedDto created = service.create(user, new WebhookRequest("x", URL, "GENERIC",
                List.of("stream.started", "stats.changed", "achievement.unlocked"), null, true));

        assertThat(created.webhook().events()).containsExactly("stream.started");
    }

    @Test
    void theProposedSubscriptionListHasNoGameEvent() {
        assertThat(service.stateIfEnabled(user).eventTypes()).contains("stream.started")
                .doesNotContain("achievement.unlocked", "stats.changed", "stats.threshold_crossed");
    }

    private static WebhookRequest discord(List<String> events, String content) {
        return new WebhookRequest("Discord", URL, "DISCORD", events, content, true);
    }

    @Test
    void discordContent_unionScope_acceptsAVariableOfOneEvent_withStar() {
        service.create(user, discord(List.of("*"), "{{ACHIEVEMENT_NAME}} {{HAS_GAME ? [[a]] : [[b]]}}"));

        verify(webhooks).save(any());
    }

    @Test
    void discordContent_unionScope_ofTheSubscribedEventsOnly() {
        assertThatThrownBy(() -> service.create(user, discord(List.of("stream.started"), "{{RAIDER}}")))
                .isInstanceOfSatisfying(fr.enimaloc.catapult.api.error.TemplateInvalidException.class,
                        e -> assertThat(e.problems()).singleElement().satisfies(p -> {
                            assertThat(p.path()).isNull();
                            assertThat(p.problem().name()).isEqualTo("RAIDER");
                            assertThat(p.problem().start()).isZero();
                        }));
    }

    @Test
    void discordContent_refusesUnknown_withPosition() {
        assertThatThrownBy(() -> service.update(user, stored("Discord").getId(),
                discord(List.of("*"), "salut {{FOO_BAR}}")))
                .isInstanceOfSatisfying(fr.enimaloc.catapult.api.error.TemplateInvalidException.class,
                        e -> assertThat(e.problems().getFirst().problem().start()).isEqualTo(6));
    }

    @Test
    void discordContent_experimentVariables_onlyWhenOpen() {
        assertThatThrownBy(() -> service.create(user, discord(List.of("*"), "{{DROP_NAME}}")))
                .isInstanceOf(fr.enimaloc.catapult.api.error.TemplateInvalidException.class);

        org.mockito.Mockito.when(streamVariables.openExperiments(user))
                .thenReturn(java.util.Set.of(fr.enimaloc.catapult.common.template.TemplateCatalog.DROPS_EXPERIMENT));
        service.create(user, discord(List.of("*"), "{{DROP_NAME}}"));
    }

    @Test
    void everyOutboundEventHasATemplateScope() {
        for (OutboundEventType type : OutboundEventType.values()) {
            assertThat(fr.enimaloc.catapult.common.template.TemplateCatalog.event(type.wireName())).isNotNull();
        }
        assertThat(fr.enimaloc.catapult.common.template.TemplateCatalog.allEvents())
                .hasSize(OutboundEventType.values().length);
    }

    @Test
    void discordContent_acceptsCardRoutedGameEventVariables() {
        service.create(user, discord(List.of("stream.started"), "{{ACHIEVEMENT_NAME}} {{KILLS}}"));

        verify(webhooks).save(any());
        assertThatThrownBy(() -> service.create(user, discord(List.of("stream.started"), "{{NOPE}}")))
                .isInstanceOf(fr.enimaloc.catapult.api.error.TemplateInvalidException.class);
    }
}
