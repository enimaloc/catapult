package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.api.error.ApiProblem;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRuleRequest;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventRulesStateDto;
import fr.enimaloc.catapult.common.dto.gameevents.GameEventStatOptionDto;
import fr.enimaloc.catapult.common.error.ErrorCode;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.GameEventRule;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.repository.gameevents.GameEventRuleRepository;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamAchievementSchema;
import fr.enimaloc.catapult.service.enrichment.steamstats.SteamStatsService;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GameEventRuleServiceTest {

    private final GameEventRuleRepository rules = mock(GameEventRuleRepository.class);
    private final GameBindingRepository bindings = mock(GameBindingRepository.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final SteamStatsService steam = mock(SteamStatsService.class);
    private final GameEventSources sources = mock(GameEventSources.class);
    private final GameEventRouteService routeService = mock(GameEventRouteService.class);
    private GameEventRuleService service;
    private UserAccount user;
    private GameBinding binding;

    @BeforeEach
    void setUp() {
        service = new GameEventRuleService(rules, bindings, users, steam, sources, new GameEventsProperties(),
                routeService, Clock.fixed(Instant.parse("2026-12-03T20:00:00Z"), ZoneOffset.UTC));
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        binding = binding(GameBinding.SourceType.STEAM, "730");
        when(bindings.findByIdAndUser(binding.getId(), user)).thenReturn(Optional.of(binding));
        when(users.lockById(user.getId())).thenReturn(Optional.of(user));
        when(rules.save(any())).thenAnswer(inv -> {
            GameEventRule rule = inv.getArgument(0);
            rule.setId(UUID.randomUUID());
            return rule;
        });
        when(sources.coverage(any())).thenReturn(new GameEventSources.Coverage(null,
                java.util.Set.of(ProviderKey.STEAM, ProviderKey.FACEIT)));
        when(steam.schemaStats(eq("730"), any())).thenReturn(List.of(
                new SteamAchievementSchema.StatDefinition("total_kills", "Kills")));
    }

    private GameBinding binding(GameBinding.SourceType type, String sourceId) {
        GameBinding binding = new GameBinding();
        binding.setId(UUID.randomUUID());
        binding.setUser(user);
        binding.setSourceType(type);
        binding.setSourceId(sourceId);
        return binding;
    }

    private static GameEventRule rule(GameBinding binding, String provider, String key, String threshold,
                                      String direction) {
        GameEventRule rule = new GameEventRule();
        rule.setId(UUID.randomUUID());
        rule.setBinding(binding);
        rule.setProvider(provider);
        rule.setStatKey(key);
        rule.setThreshold(threshold == null ? null : new BigDecimal(threshold));
        rule.setDirection(direction);
        return rule;
    }

    @Test
    void otherMembersBindingIs404() {
        UUID unknown = UUID.randomUUID();
        when(bindings.findByIdAndUser(unknown, user)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.state(user, unknown))
                .isInstanceOfSatisfying(ApiProblem.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.NOT_FOUND));
        assertThatThrownBy(() -> service.add(user, unknown, new GameEventRuleRequest("faceit", "elo", null, null)))
                .isInstanceOf(ApiProblem.class);
    }

    @Test
    void addsARuleUnderTheMembersLock() {
        GameEventRuleDto added = service.add(user, binding.getId(),
                new GameEventRuleRequest("faceit", "elo", new BigDecimal("2000"), "UP"));

        assertThat(added.statName()).isEqualTo("Elo");
        assertThat(added.direction()).isEqualTo("UP");
        var order = inOrder(users, rules);
        order.verify(users).lockById(user.getId());
        order.verify(rules).countByBinding(binding);
        order.verify(rules).save(any());
        verify(routeService).createRuleLine(any(GameEventRule.class));
    }

    @Test
    void eleventhRuleIsRefused() {
        when(rules.countByBinding(binding)).thenReturn(10L);

        assertThatThrownBy(() -> service.add(user, binding.getId(), new GameEventRuleRequest("faceit", "elo", null, null)))
                .isInstanceOfSatisfying(ApiProblem.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.LIMIT_REACHED));
        verify(rules, never()).save(any());
    }

    @Test
    void thresholdOnRankIsInvalid() {
        assertThatThrownBy(() -> service.add(user, binding.getId(),
                new GameEventRuleRequest("riot", "solo", BigDecimal.ONE, "UP")))
                .isInstanceOfSatisfying(ApiProblem.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID));
    }

    @Test
    void halfAThresholdOrAnUnknownStatIsInvalid() {
        assertThatThrownBy(() -> service.add(user, binding.getId(),
                new GameEventRuleRequest("faceit", "elo", BigDecimal.ONE, null))).isInstanceOf(ApiProblem.class);
        assertThatThrownBy(() -> service.add(user, binding.getId(),
                new GameEventRuleRequest("faceit", "elo", null, "UP"))).isInstanceOf(ApiProblem.class);
        assertThatThrownBy(() -> service.add(user, binding.getId(),
                new GameEventRuleRequest("faceit", "nope", null, null))).isInstanceOf(ApiProblem.class);
        assertThatThrownBy(() -> service.add(user, binding.getId(),
                new GameEventRuleRequest("nope", "elo", null, null))).isInstanceOf(ApiProblem.class);
    }

    @Test
    void steamOptionsIncludeSchemaStats() {
        GameEventRulesStateDto state = service.state(user, binding.getId());

        assertThat(state.options()).anySatisfy(option -> {
            assertThat(option.provider()).isEqualTo("steam");
            assertThat(option.statKey()).isEqualTo("total_kills");
            assertThat(option.label()).isEqualTo("Kills");
            assertThat(option.numeric()).isTrue();
        });
        assertThat(state.options()).anyMatch(option -> option.provider().equals("faceit"));
        assertThat(state.limit()).isEqualTo(10);
        assertThat(service.add(user, binding.getId(), new GameEventRuleRequest("steam", "total_kills", null, null))
                .statName()).isEqualTo("Kills");
    }

    @Test
    void optionsKeepOnlyTheSourcesThatCoverTheCardsGame() {
        GameEventRulesStateDto state = service.state(user, binding.getId());

        assertThat(state.options()).extracting(GameEventStatOptionDto::provider).containsOnly("steam", "faceit");
        verify(sources).coverage(new DetectedGame("730", GameBinding.SourceType.STEAM, null));
        assertThatThrownBy(() -> service.add(user, binding.getId(), new GameEventRuleRequest("xbox", "gamerscore",
                null, null))).isInstanceOfSatisfying(ApiProblem.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID));
    }

    @Test
    void aSteamGameWithoutStatsOfItsOwn_stillOffersItsAchievementsUnlocked() {
        when(steam.schemaStats(eq("730"), any())).thenReturn(List.of());

        GameEventRulesStateDto state = service.state(user, binding.getId());

        assertThat(state.options()).anySatisfy(option -> {
            assertThat(option.provider()).isEqualTo("steam");
            assertThat(option.statKey()).isEqualTo("achievements");
            assertThat(option.numeric()).isTrue();
        });
    }

    @Test
    void aFailedReadOfTheSteamStatsIsLoggedAsAWarning() {
        when(steam.schemaStats(eq("730"), any())).thenThrow(new IllegalStateException("Steam down"));
        Logger logger = (Logger) LoggerFactory.getLogger(GameEventRuleService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            GameEventRulesStateDto state = service.state(user, binding.getId());

            assertThat(state.options()).extracting(GameEventStatOptionDto::statKey).doesNotContain("total_kills");
            assertThat(appender.list).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getFormattedMessage()).contains("730").contains("Steam down");
            });
        } finally {
            logger.detachAppender(appender);
        }
    }

    /** The state reads a Steam schema through the enrichment cache, which a read-only transaction never stores. */
    @Test
    void theStateMayStoreTheSteamSchemaItReads() throws NoSuchMethodException {
        Transactional tx = GameEventRuleService.class.getMethod("state", UserAccount.class, UUID.class)
                .getAnnotation(Transactional.class);

        assertThat(tx).isNotNull();
        assertThat(tx.readOnly()).isFalse();
    }

    @Test
    void aCardOffSteamListsNoSteamStats() {
        GameBinding onXbox = binding(GameBinding.SourceType.XBOX, "1234");
        when(bindings.findByIdAndUser(onXbox.getId(), user)).thenReturn(Optional.of(onXbox));
        when(sources.coverage(any())).thenReturn(new GameEventSources.Coverage(null, java.util.Set.of(ProviderKey.XBOX)));

        GameEventRulesStateDto state = service.state(user, onXbox.getId());

        assertThat(state.options()).extracting(GameEventStatOptionDto::provider).containsOnly("xbox");
        verify(steam, never()).schemaStats(any(), any());
    }

    @Test
    void aRuleOnASourceNoLongerOfferedKeepsItsName() {
        GameEventRule old = rule(binding, "riot", "solo", null, null);
        when(rules.findByBindingOrderByCreatedAt(binding)).thenReturn(List.of(old));
        String solo = NotableStats.of(ProviderKey.RIOT).stream().filter(stat -> stat.key().equals("solo"))
                .findFirst().orElseThrow().name();

        assertThat(service.state(user, binding.getId()).rules()).singleElement()
                .satisfies(rule -> assertThat(rule.statName()).isEqualTo(solo));
    }

    @Test
    void deletesOnlyTheCardsRule() {
        GameEventRule mine = rule(binding, "faceit", "elo", null, null);
        when(rules.findByIdAndBinding(mine.getId(), binding)).thenReturn(Optional.of(mine));

        service.delete(user, binding.getId(), mine.getId());
        verify(rules).delete(mine);

        UUID other = UUID.randomUUID();
        when(rules.findByIdAndBinding(other, binding)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete(user, binding.getId(), other)).isInstanceOf(ApiProblem.class);
    }

    @Test
    void variantSessionGetsParentRules() {
        GameBinding variant = binding(GameBinding.SourceType.BATTLENET, "WoW:Forever");
        GameBinding parent = binding(GameBinding.SourceType.BATTLENET, "WoW");
        when(bindings.findByUserAndSourceIdAndSourceType(user, "WoW:Forever", GameBinding.SourceType.BATTLENET))
                .thenReturn(Optional.of(variant));
        when(bindings.findByUserAndSourceIdAndSourceType(user, "WoW", GameBinding.SourceType.BATTLENET))
                .thenReturn(Optional.of(parent));
        GameEventRule level = rule(variant, "blizzard", "level", null, null);
        GameEventRule mythic = rule(parent, "blizzard", "mythicRating", "2500", "UP");
        when(rules.findByBindingIn(anyCollection())).thenReturn(List.of(level, mythic,
                rule(parent, "bogus", "x", null, null)));

        List<RuleSpec> specs = service.rulesFor(user, new DetectedGame("WoW:Forever", GameBinding.SourceType.BATTLENET,
                "WoW"));

        assertThat(specs).containsExactlyInAnyOrder(
                new RuleSpec(level.getId(), ProviderKey.BLIZZARD, "level", null, null),
                new RuleSpec(mythic.getId(), ProviderKey.BLIZZARD, "mythicRating", new BigDecimal("2500"),
                        RuleSpec.Direction.UP));
    }

    @Test
    void theSameRuleTwiceIsInvalidNotAServerError() {
        when(rules.findByBindingOrderByCreatedAt(binding)).thenReturn(List.of(
                rule(binding, "faceit", "elo", "2000.0000", "UP")));

        assertThatThrownBy(() -> service.add(user, binding.getId(),
                new GameEventRuleRequest("faceit", "elo", new BigDecimal("2000"), "UP")))
                .isInstanceOfSatisfying(ApiProblem.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.INVALID));
        verify(rules, never()).save(any());
    }

    @Test
    void aThresholdTheColumnCannotHoldIsInvalid() {
        assertThatThrownBy(() -> service.add(user, binding.getId(),
                new GameEventRuleRequest("faceit", "elo", new BigDecimal("1e30"), "UP"))).isInstanceOf(ApiProblem.class);
        assertThatThrownBy(() -> service.add(user, binding.getId(),
                new GameEventRuleRequest("faceit", "elo", new BigDecimal("0.00001"), "UP"))).isInstanceOf(ApiProblem.class);
    }

    @Test
    void theSameThresholdOnAVariantAndItsParentKeepsBothRulesNormalized() {
        GameBinding variant = binding(GameBinding.SourceType.BATTLENET, "WoW:Forever");
        GameBinding parent = binding(GameBinding.SourceType.BATTLENET, "WoW");
        when(bindings.findByUserAndSourceIdAndSourceType(user, "WoW:Forever", GameBinding.SourceType.BATTLENET))
                .thenReturn(Optional.of(variant));
        when(bindings.findByUserAndSourceIdAndSourceType(user, "WoW", GameBinding.SourceType.BATTLENET))
                .thenReturn(Optional.of(parent));
        when(rules.findByBindingIn(anyCollection())).thenReturn(List.of(
                rule(variant, "blizzard", "level", "80", "UP"), rule(parent, "blizzard", "level", "80.0000", "UP")));

        // each rule has its own line: the diff merges them into one event sent to both
        assertThat(service.rulesFor(user, new DetectedGame("WoW:Forever", GameBinding.SourceType.BATTLENET, "WoW")))
                .extracting(RuleSpec::threshold).containsExactly(new BigDecimal("80"), new BigDecimal("80"));
    }
}
