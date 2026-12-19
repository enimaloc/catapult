package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.EventDestination;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.domain.gameevents.EventScope;
import fr.enimaloc.catapult.domain.gameevents.GameEventLine;
import fr.enimaloc.catapult.domain.gameevents.GameEventRule;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookFormat;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.repository.gameevents.GameEventLineRepository;
import fr.enimaloc.catapult.repository.gameevents.GameEventRouteRepository;
import fr.enimaloc.catapult.service.notification.TwitchatWidgetSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/** The resolution of where an event goes, and the customizing of lines, over the entities (H2). */
@DataJpaTest(properties = {
        "spring.flyway.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.datasource.url=jdbc:h2:mem:routetest;DB_CLOSE_DELAY=-1;MODE=PostgreSQL;NON_KEYWORDS=KEY,VALUE",
        "logging.level.org.hibernate.tool.schema=ERROR"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(GameEventRouteService.class)
class GameEventRouteServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-05T12:00:00Z");

    @Autowired GameEventRouteService service;
    @Autowired GameEventLineRepository lines;
    @Autowired GameEventRouteRepository routes;
    @Autowired TestEntityManager em;
    @MockitoBean TwitchatWidgetSettingsService twitchat;

    private UserAccount user;
    private GameBinding lol;
    private Webhook discord;
    private Webhook slack;

    @BeforeEach
    void setUp() {
        user = new UserAccount();
        user.setTwitchUsername("streamer1");
        em.persist(user);
        lol = binding("LoL", "lol", GameBinding.Status.AUTO);
        discord = webhook("Discord");
        slack = webhook("Slack");
    }

    private GameBinding binding(String name, String sourceId, GameBinding.Status status) {
        GameBinding binding = new GameBinding();
        binding.setUser(user);
        binding.setSourceId(sourceId);
        binding.setSourceType(GameBinding.SourceType.BATTLENET);
        binding.setSourceName(name);
        binding.setStatus(status);
        return em.persist(binding);
    }

    private Webhook webhook(String name) {
        Webhook webhook = new Webhook();
        webhook.setUser(user);
        webhook.setName(name);
        webhook.setUrlEnc("enc");
        webhook.setUrlHost("example.com");
        webhook.setFormat(WebhookFormat.GENERIC);
        webhook.setSecretEnc("enc");
        webhook.setEvents("*");
        webhook.setEnabled(true);
        webhook.setCreatedAt(NOW);
        webhook.setUpdatedAt(NOW);
        return em.persist(webhook);
    }

    private void tick(EventScope scope, GameBinding binding, EventLineKind kind, EventDestination dest,
                      Webhook webhook) {
        service.set(user, scope, binding == null ? null : binding.getId(), kind, null, dest,
                webhook == null ? null : webhook.getId(), true);
    }

    private void untick(EventScope scope, GameBinding binding, EventLineKind kind, EventDestination dest,
                        Webhook webhook) {
        service.set(user, scope, binding == null ? null : binding.getId(), kind, null, dest,
                webhook == null ? null : webhook.getId(), false);
    }

    private Targets resolve(GameBinding binding, GameBinding parent, boolean incomplete, EventLineKind kind) {
        em.flush();
        em.clear();
        return service.resolve(user, binding, parent, incomplete, kind);
    }

    @Test
    void customizedEmptyBindingLineSendsNothingEvenIfDefaultHasDestinations() {
        tick(EventScope.ALL_GAMES, null, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);
        untick(EventScope.BINDING, lol, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);

        assertThat(resolve(lol, null, false, EventLineKind.MATCH_ENDED)).isEqualTo(Targets.NONE);
    }

    @Test
    void unCustomizedBindingLineFollowsAllGames() {
        tick(EventScope.ALL_GAMES, null, EventLineKind.ACHIEVEMENTS, EventDestination.WEBHOOK, discord);
        tick(EventScope.ALL_GAMES, null, EventLineKind.ACHIEVEMENTS, EventDestination.TWITCHAT, null);

        assertThat(resolve(lol, null, false, EventLineKind.ACHIEVEMENTS))
                .isEqualTo(new Targets(Set.of(discord.getId()), true));
        assertThat(resolve(lol, null, false, EventLineKind.MATCH_ENDED)).isEqualTo(Targets.NONE);
    }

    @Test
    void incompleteGameUsesIncompleteBlockWhenCustomized() {
        tick(EventScope.ALL_GAMES, null, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);
        tick(EventScope.INCOMPLETE, null, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, slack);
        untick(EventScope.INCOMPLETE, null, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);

        assertThat(resolve(null, null, true, EventLineKind.MATCH_ENDED))
                .isEqualTo(new Targets(Set.of(slack.getId()), false));
        assertThat(resolve(null, null, false, EventLineKind.MATCH_ENDED))
                .isEqualTo(new Targets(Set.of(discord.getId()), false));
    }

    @Test
    void incompleteGameFallsBackToAllGamesWhenIncompleteBlockNotCustomized() {
        tick(EventScope.ALL_GAMES, null, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);

        assertThat(resolve(null, null, true, EventLineKind.MATCH_ENDED))
                .isEqualTo(new Targets(Set.of(discord.getId()), false));
    }

    @Test
    void variantFollowsParentLineBeforeDefaults() {
        GameBinding variant = binding("WoW Classic", "WoW:Classic", GameBinding.Status.AUTO);
        GameBinding parent = binding("WoW", "WoW", GameBinding.Status.AUTO);
        tick(EventScope.ALL_GAMES, null, EventLineKind.ACHIEVEMENTS, EventDestination.WEBHOOK, discord);
        tick(EventScope.BINDING, parent, EventLineKind.ACHIEVEMENTS, EventDestination.WEBHOOK, slack);
        untick(EventScope.BINDING, parent, EventLineKind.ACHIEVEMENTS, EventDestination.WEBHOOK, discord);

        assertThat(resolve(variant, parent, false, EventLineKind.ACHIEVEMENTS))
                .isEqualTo(new Targets(Set.of(slack.getId()), false));
    }

    @Test
    void customizingCopiesTheDefaultDestinationsFirst() {
        tick(EventScope.ALL_GAMES, null, EventLineKind.NOTABLE_STATS, EventDestination.WEBHOOK, discord);
        tick(EventScope.ALL_GAMES, null, EventLineKind.NOTABLE_STATS, EventDestination.TWITCHAT, null);

        untick(EventScope.BINDING, lol, EventLineKind.NOTABLE_STATS, EventDestination.TWITCHAT, null);

        assertThat(resolve(lol, null, false, EventLineKind.NOTABLE_STATS))
                .isEqualTo(new Targets(Set.of(discord.getId()), false));
        // The default itself is untouched.
        assertThat(resolve(null, null, false, EventLineKind.NOTABLE_STATS))
                .isEqualTo(new Targets(Set.of(discord.getId()), true));
    }

    @Test
    void resetRemovesTheLineAndItsRoutes() {
        tick(EventScope.ALL_GAMES, null, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);
        tick(EventScope.BINDING, lol, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, slack);
        untick(EventScope.BINDING, lol, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);

        service.reset(user, EventScope.BINDING, lol.getId(), EventLineKind.MATCH_ENDED);

        assertThat(resolve(lol, null, false, EventLineKind.MATCH_ENDED))
                .isEqualTo(new Targets(Set.of(discord.getId()), false));
        assertThat(lines.findAll()).extracting(GameEventLine::getScope).containsExactly(EventScope.ALL_GAMES);
        assertThat(routes.findAll()).hasSize(1);
    }

    @Test
    void hasAnyRouteIgnoresDisabledWebhooksAndDisabledTwitchat() {
        assertThat(service.hasAnyRoute(user)).isFalse();
        tick(EventScope.ALL_GAMES, null, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);
        tick(EventScope.ALL_GAMES, null, EventLineKind.MATCH_ENDED, EventDestination.TWITCHAT, null);
        discord.setEnabled(false);
        em.flush();
        em.clear();

        when(twitchat.isEnabled(user)).thenReturn(false);
        assertThat(service.hasAnyRoute(user)).isFalse();
        when(twitchat.isEnabled(user)).thenReturn(true);
        assertThat(service.hasAnyRoute(user)).isTrue();
    }

    @Test
    void hasAnyRouteSeesAnEnabledWebhook() {
        tick(EventScope.BINDING, lol, EventLineKind.ACHIEVEMENTS, EventDestination.WEBHOOK, slack);
        em.flush();

        assertThat(service.hasAnyRoute(user)).isTrue();
    }

    @Test
    void usagesOfListsBindingsAndDefaults() {
        tick(EventScope.ALL_GAMES, null, EventLineKind.ACHIEVEMENTS, EventDestination.WEBHOOK, discord);
        tick(EventScope.BINDING, lol, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);
        tick(EventScope.BINDING, lol, EventLineKind.NOTABLE_STATS, EventDestination.WEBHOOK, slack);
        em.flush();
        em.clear();

        List<GameEventRouteService.RouteUsage> usages = service.usagesOf(discord.getId());

        assertThat(usages).containsExactly(
                new GameEventRouteService.RouteUsage(EventScope.BINDING, lol.getId(), "LoL",
                        EventLineKind.MATCH_ENDED, null),
                new GameEventRouteService.RouteUsage(EventScope.ALL_GAMES, null, null,
                        EventLineKind.ACHIEVEMENTS, null));
    }

    @Test
    void setRefusesAWebhookOfSomeoneElse() {
        UserAccount other = new UserAccount();
        other.setTwitchUsername("other");
        em.persist(other);

        assertThatThrownBy(() -> service.set(other, EventScope.ALL_GAMES, null, EventLineKind.MATCH_ENDED, null,
                EventDestination.WEBHOOK, discord.getId(), true)).isInstanceOf(ApiProblem.class);
    }

    @Test
    void setRefusesABindingOfSomeoneElse() {
        UserAccount other = new UserAccount();
        other.setTwitchUsername("other");
        em.persist(other);

        assertThatThrownBy(() -> service.set(other, EventScope.BINDING, lol.getId(), EventLineKind.MATCH_ENDED,
                null, EventDestination.TWITCHAT, null, true)).isInstanceOf(ApiProblem.class);
    }

    private GameEventRule rule(GameBinding binding, String statKey) {
        GameEventRule rule = new GameEventRule();
        rule.setBinding(binding);
        rule.setProvider("riot");
        rule.setStatKey(statKey);
        rule.setCreatedAt(NOW);
        GameEventRule saved = em.persist(rule);
        service.createRuleLine(saved);
        return saved;
    }

    private Targets resolveRule(GameEventRule rule) {
        em.flush();
        em.clear();
        return service.resolveRule(rule.getId());
    }

    @Test
    void aNewRuleSendsNowhere() {
        GameEventRule rank = rule(lol, "rank");

        assertThat(resolveRule(rank)).isEqualTo(Targets.NONE);
    }

    @Test
    void tickingTwitchatOnARuleSendsItThere() {
        GameEventRule rank = rule(lol, "rank");

        service.set(user, EventScope.BINDING, lol.getId(), EventLineKind.RULE, rank.getId(),
                EventDestination.TWITCHAT, null, true);

        assertThat(resolveRule(rank)).isEqualTo(new Targets(Set.of(), true));
    }

    @Test
    void aRuleNeverFallsBackToAllGames() {
        tick(EventScope.ALL_GAMES, null, EventLineKind.NOTABLE_STATS, EventDestination.WEBHOOK, discord);
        tick(EventScope.ALL_GAMES, null, EventLineKind.ACHIEVEMENTS, EventDestination.TWITCHAT, null);
        GameEventRule rank = rule(lol, "rank");

        assertThat(resolveRule(rank)).isEqualTo(Targets.NONE);
    }

    @Test
    void setRefusesAMissingScopeOrAScopeThatDoesNotFitTheCard() {
        assertInvalid(() -> service.set(user, null, null, EventLineKind.MATCH_ENDED, null,
                EventDestination.TWITCHAT, null, true));
        assertInvalid(() -> service.set(user, EventScope.ALL_GAMES, lol.getId(), EventLineKind.MATCH_ENDED, null,
                EventDestination.TWITCHAT, null, true));
        assertInvalid(() -> service.set(user, EventScope.BINDING, null, EventLineKind.MATCH_ENDED, null,
                EventDestination.TWITCHAT, null, true));
        assertInvalid(() -> service.set(user, EventScope.ALL_GAMES, null, EventLineKind.RULE, null,
                EventDestination.TWITCHAT, null, true));
        assertInvalid(() -> service.set(user, EventScope.ALL_GAMES, null, null, null,
                EventDestination.TWITCHAT, null, true));
        assertInvalid(() -> service.set(user, EventScope.ALL_GAMES, null, EventLineKind.MATCH_ENDED, null,
                null, null, true));
        em.flush();
        assertThat(lines.findAll()).isEmpty();
    }

    @Test
    void resetRefusesAMissingScopeOrAScopeThatDoesNotFitTheCard() {
        assertInvalid(() -> service.reset(user, null, null, EventLineKind.MATCH_ENDED));
        assertInvalid(() -> service.reset(user, EventScope.INCOMPLETE, lol.getId(), EventLineKind.MATCH_ENDED));
        assertInvalid(() -> service.reset(user, EventScope.BINDING, null, EventLineKind.MATCH_ENDED));
        assertInvalid(() -> service.reset(user, EventScope.ALL_GAMES, null, null));
    }

    @Test
    void aRuleIsTickedOnlyFromItsOwnCard() {
        GameEventRule rank = rule(lol, "rank");
        GameBinding wow = binding("WoW", "wow", GameBinding.Status.AUTO);

        assertThatThrownBy(() -> service.set(user, EventScope.BINDING, wow.getId(), EventLineKind.RULE,
                rank.getId(), EventDestination.TWITCHAT, null, true))
                .isInstanceOfSatisfying(ApiProblem.class,
                        problem -> assertThat(problem.code()).isEqualTo(ErrorCode.NOT_FOUND));
        assertThat(resolveRule(rank)).isEqualTo(Targets.NONE);
    }

    @Test
    void ownAndInheritedTellWhatACardLineDoesAndWouldFollow() {
        tick(EventScope.ALL_GAMES, null, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);
        em.flush();
        em.clear();

        assertThat(service.own(user, EventScope.BINDING, lol, EventLineKind.MATCH_ENDED)).isEmpty();
        assertThat(service.inherited(user, EventScope.BINDING, lol, EventLineKind.MATCH_ENDED))
                .isEqualTo(new Targets(Set.of(discord.getId()), false));
        assertThat(service.inherited(user, EventScope.INCOMPLETE, null, EventLineKind.MATCH_ENDED))
                .isEqualTo(new Targets(Set.of(discord.getId()), false));
        assertThat(service.inherited(user, EventScope.ALL_GAMES, null, EventLineKind.MATCH_ENDED))
                .isEqualTo(Targets.NONE);

        untick(EventScope.BINDING, lol, EventLineKind.MATCH_ENDED, EventDestination.WEBHOOK, discord);
        em.flush();
        em.clear();
        assertThat(service.own(user, EventScope.BINDING, lol, EventLineKind.MATCH_ENDED)).contains(Targets.NONE);
    }

    private static void assertInvalid(org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOfSatisfying(ApiProblem.class,
                problem -> assertThat(problem.code()).isEqualTo(ErrorCode.INVALID));
    }
}
