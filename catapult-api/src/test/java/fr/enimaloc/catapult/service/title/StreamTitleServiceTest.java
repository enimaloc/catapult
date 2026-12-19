package fr.enimaloc.catapult.service.title;

import fr.enimaloc.catapult.api.error.TemplateInvalidException;
import fr.enimaloc.catapult.common.template.PathProblem;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateProblem;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.account.UserSettings;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.title.StreamTitleState;
import fr.enimaloc.catapult.repository.title.StreamTitleStateRepository;
import fr.enimaloc.catapult.service.experiment.ExperimentService;
import fr.enimaloc.catapult.service.title.StreamTitleService.PlannedTitle;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StreamTitleServiceTest {

    @Mock ExperimentService experimentService;
    @Mock StreamTitleStateRepository stateRepository;
    @Mock fr.enimaloc.catapult.service.drops.DropsGate dropsGate;
    @Mock fr.enimaloc.catapult.service.drops.DropsCatalog dropsCatalog;
    @Mock fr.enimaloc.catapult.service.gueststar.GuestStarRoster roster;
    @Mock fr.enimaloc.catapult.service.gueststar.GuestStarConsent consent;

    StreamTitleService service;
    UserAccount user;
    UserSettings settings;

    @BeforeEach
    void setUp() {
        service = new StreamTitleService(experimentService, stateRepository, dropsGate, dropsCatalog, roster, consent);
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        settings = new UserSettings();
        settings.setTitleFeatureEnabled(true);
        settings.setTitleTemplate("Playing {{GAME}} with chat");
        when(experimentService.isRolledOut(user, StreamTitleService.EXPERIMENT_KEY)).thenReturn(true);
        when(stateRepository.findById(user.getId())).thenReturn(Optional.empty());
        when(consent.hasScope(user)).thenReturn(true);
    }

    private static Supplier<Optional<String>> current(String title) {
        return () -> Optional.ofNullable(title);
    }

    /** A detected game's binding, its category named as Twitch names the game. */
    private static GameBinding binding(String gameName, String title) {
        GameBinding binding = new GameBinding();
        binding.setSourceName(gameName);
        binding.setTwitchGameName(gameName);
        binding.setTitle(title);
        return binding;
    }

    private void remembered(String original, String lastSent) {
        StreamTitleState state = new StreamTitleState(user.getId());
        state.setOriginalTitle(original);
        state.setLastSentTitle(lastSent);
        when(stateRepository.findById(user.getId())).thenReturn(Optional.of(state));
    }

    private Optional<String> titleFor(GameBinding binding, Supplier<Optional<String>> current) {
        return service.titleFor(user, settings, binding, false, current).map(PlannedTitle::title);
    }

    @Test
    void theChannelWideTemplate_namesTheCategory() {
        assertThat(titleFor(binding("Hades II", null), current("Old"))).contains("Playing Hades II with chat");
    }

    @Test
    void aGamesOwnTitle_winsOverTheTemplate() {
        assertThat(titleFor(binding("Hades II", "{{GAME}} — blind run"), current("Old"))).contains("Hades II — blind run");
    }

    @Test
    void aBlankGameTitle_fallsBackToTheTemplate() {
        assertThat(titleFor(binding("Hades II", "  "), current("Old"))).contains("Playing Hades II with chat");
    }

    @Test
    void nothing_andNothingRead_whenTheStreamerHasntTurnedItOn() {
        settings.setTitleFeatureEnabled(false);
        AtomicInteger reads = new AtomicInteger();
        Supplier<Optional<String>> counted = () -> {
            reads.incrementAndGet();
            return Optional.of("Old");
        };

        assertThat(titleFor(binding("Hades II", "Mine"), counted)).isEmpty();
        assertThat(service.titleForNoGame(user, settings, false, counted)).isEmpty();
        assertThat(service.titleFor(user, null, binding("Hades II", "Mine"), false, counted)).isEmpty();
        assertThat(reads).hasValue(0);
    }

    @Test
    void nothing_outsideTheExperiment_whichIsOnlyRead() {
        when(experimentService.isRolledOut(user, StreamTitleService.EXPERIMENT_KEY)).thenReturn(false);

        assertThat(titleFor(binding("Hades II", "Mine"), current("Old"))).isEmpty();
        verify(experimentService, never()).evaluateGate(any(), anyString());
    }

    @Test
    void nothing_withoutATitleOrTemplate() {
        settings.setTitleTemplate(null);

        assertThat(titleFor(binding("Hades II", null), current("Old"))).isEmpty();
    }

    @Test
    void gameIsTheGameDetected_categoryTheTwitchCategory() {
        settings.setTitleTemplate("{{GAME}} in {{CATEGORY}}");
        GameBinding binding = binding("Hades II", null);
        binding.setSourceName("Hades II: Early Access");

        assertThat(titleFor(binding, current("Old"))).contains("Hades II: Early Access in Hades II");
    }

    @Test
    void aTransientBindingsGame_isTheOneItNames() {
        settings.setTitleTemplate("{{GAME}}|{{CATEGORY}}");
        GameBinding fallback = binding("Just Chatting", null);
        fallback.setSourceName("incomplete-fallback");
        fallback.setGameName("Some Indie Game");
        assertThat(titleFor(fallback, current("Old"))).contains("Some Indie Game|Just Chatting");

        fallback.setGameName("");
        assertThat(titleFor(fallback, current("Old"))).contains("|Just Chatting");
    }

    @Test
    void theNoGameTitle_isItsOwn_elseTheTemplate_withNoGame() {
        settings.setNoGameTwitchGameName("Just Chatting");
        settings.setTitleTemplate("Playing {{GAME}} in {{CATEGORY}}");
        assertThat(service.titleForNoGame(user, settings, false, current("Old")).map(PlannedTitle::title))
                .contains("Playing  in Just Chatting");

        settings.setNoGameTitle("Chatting in {{CATEGORY}}");
        assertThat(service.titleForNoGame(user, settings, false, current("Old")).map(PlannedTitle::title))
                .contains("Chatting in Just Chatting");
    }

    @Test
    void theTitleBefore_isReadOnce_andCarriedForWhatIsRemembered() {
        settings.setTitleTemplate("{{TITLE}} | {{GAME}} | {{TITLE}}");
        AtomicInteger reads = new AtomicInteger();

        Optional<PlannedTitle> planned = service.titleFor(user, settings, binding("Doom", null), false, () -> {
            reads.incrementAndGet();
            return Optional.of("Chill $ night");
        });

        assertThat(planned).contains(new PlannedTitle("Chill $ night | Doom | Chill $ night", Optional.of("Chill $ night")));
        assertThat(reads).hasValue(1);
    }

    @Test
    void aTitleVariableThatCantBeRead_leavesTheTitleAlone_butOthersAreStillSent() {
        settings.setTitleTemplate("{{TITLE}} | {{GAME}}");
        assertThat(titleFor(binding("Doom", null), Optional::empty)).isEmpty();

        settings.setTitleTemplate("Now: {{GAME}}");
        assertThat(service.titleFor(user, settings, binding("Doom", null), false, Optional::empty))
                .contains(new PlannedTitle("Now: Doom", Optional.empty()));
    }

    @Test
    void theOriginalTitle_isTheStreamersOwn_untilCatapultChangedIt() {
        settings.setTitleTemplate("{{ORIGINAL_TITLE}} — {{GAME}}");

        // Never sent anything: the title found is the streamer's
        assertThat(titleFor(binding("Doom", null), current("Chill night"))).contains("Chill night — Doom");

        // Still the one Catapult sent: the remembered original
        remembered("Chill night", "Chill night — Doom");
        assertThat(titleFor(binding("Hades", null), current("Chill night — Doom"))).contains("Chill night — Hades");

        // Changed by hand since: the new one is theirs
        assertThat(titleFor(binding("Hades", null), current("Speedrun day"))).contains("Speedrun day — Hades");
    }

    @Test
    void sent_remembersTheTitle_andTheStreamersOwnWhenItWasChangedByHand() {
        remembered("Chill night", "Chill night — Doom");

        service.sent(user, new PlannedTitle("Speedrun day — Hades", Optional.of("Speedrun day")));

        ArgumentCaptor<StreamTitleState> saved = ArgumentCaptor.forClass(StreamTitleState.class);
        verify(stateRepository).save(saved.capture());
        assertThat(saved.getValue().getOriginalTitle()).isEqualTo("Speedrun day");
        assertThat(saved.getValue().getLastSentTitle()).isEqualTo("Speedrun day — Hades");
    }

    @Test
    void sent_keepsTheOriginal_whenTheTitleBeforeWasCatapults_orUnread() {
        remembered("Chill night", "Chill night — Doom");

        service.sent(user, new PlannedTitle("Chill night — Hades", Optional.of("Chill night — Doom")));
        service.sent(user, new PlannedTitle("Chill night — Celeste", Optional.empty()));

        ArgumentCaptor<StreamTitleState> saved = ArgumentCaptor.forClass(StreamTitleState.class);
        verify(stateRepository, org.mockito.Mockito.times(2)).save(saved.capture());
        assertThat(saved.getAllValues()).allSatisfy(s -> assertThat(s.getOriginalTitle()).isEqualTo("Chill night"));
        assertThat(saved.getValue().getLastSentTitle()).isEqualTo("Chill night — Celeste");
    }

    /** With the conditions experiment on, {@code template} rendered for {@code binding} ({@code labelSent} as given). */
    private Optional<String> conditioned(String template, GameBinding binding, boolean labelSent) {
        when(experimentService.isRolledOut(user, StreamTitleService.CONDITIONS_KEY)).thenReturn(true);
        settings.setTitleTemplate(template);
        return service.titleFor(user, settings, binding, labelSent, current("Old")).map(PlannedTitle::title);
    }

    @Test
    void conditions_ofTheBindingApplied() {
        String t = "{{HAS_GAME ? [[g]] : [[-]]}}{{IS_CUSTOM ? [[c]] : [[-]]}}{{IS_INCOMPLETE ? [[i]] : [[-]]}}"
                + "{{IS_NO_GAME ? [[n]] : [[-]]}}";
        assertThat(conditioned(t, binding("Doom", null), false)).contains("g---");

        GameBinding custom = binding("Art", null);
        custom.setSourceName(fr.enimaloc.catapult.domain.binding.CustomBinding.SOURCE_NAME_PREFIX + "Art");
        custom.setGameName("Art");
        assertThat(conditioned(t, custom, false)).contains("gc--");

        GameBinding incomplete = binding("Just Chatting", null);
        incomplete.setSourceName(fr.enimaloc.catapult.service.category.CategoryChain.INCOMPLETE_FALLBACK_SOURCE);
        incomplete.setGameName("Indie");
        assertThat(conditioned(t, incomplete, false)).contains("g-i-");

        GameBinding noGame = binding("Just Chatting", null);
        noGame.setSourceName(fr.enimaloc.catapult.service.category.CategoryChain.NO_GAME_FALLBACK_SOURCE);
        noGame.setGameName("Ignored Game");
        assertThat(conditioned(t, noGame, false)).as("an ignored game is no game").contains("---n");
    }

    @Test
    void hasTw_needsTheBindingsTwsSwitchedOnAndTheChannels() {
        String t = "{{HAS_TW ? [[tw]] : [[none]]}}";
        GameBinding b = binding("Doom", null);
        b.getTws().add("spiders");
        settings.setTwFeatureEnabled(true);
        assertThat(conditioned(t, b, false)).contains("tw");

        b.setTwEnabled(false);
        assertThat(conditioned(t, b, false)).contains("none");
        b.setTwEnabled(true);
        settings.setTwFeatureEnabled(false);
        assertThat(conditioned(t, b, false)).contains("none");
        settings.setTwFeatureEnabled(true);
        b.getTws().clear();
        assertThat(conditioned(t, b, false)).contains("none");
    }

    @Test
    void isMature_isALabelSent() {
        assertThat(conditioned("{{IS_MATURE ? [[18+]] : [[all]]}}", binding("Doom", null), true)).contains("18+");
        assertThat(conditioned("{{IS_MATURE ? [[18+]] : [[all]]}}", binding("Doom", null), false)).contains("all");
    }

    @Test
    void dropEnabled_needsBothExperiments_andNamesTheSoonestCampaign() {
        user.setTwitchId("42");
        GameBinding b = binding("Delta Force", null);
        b.setTwitchGameId("1282866981");
        when(dropsCatalog.runningFor("42", "1282866981")).thenReturn(java.util.List.of(new fr.enimaloc.catapult.service.drops.DropCampaign(
                "c", "SEASON AURORA", "1282866981", "Delta Force", java.time.Instant.parse("2026-11-10T02:00:00Z"),
                java.time.Instant.parse("2026-11-25T23:30:00Z"), "https://example.test", null, false, java.util.Set.of())));
        String t = "{{DROP_ENABLED ? [[[Drops] {{DROP_NAME}} {{DROP_END}}]] : [[no drops]]}}";

        assertThat(conditioned(t, b, false)).as("drops experiment off").contains("no drops");

        when(dropsGate.isAvailableReadOnly(user)).thenReturn(true);
        assertThat(conditioned(t, b, false)).as("25/11 23:30 UTC is 26/11 in Paris").contains("[Drops] SEASON AURORA 26/11");
    }

    @Test
    void conditionsExperimentOff_leavesTheTernaryRaw() {
        settings.setTitleTemplate("{{HAS_GAME ? [[g]] : [[-]]}}");

        assertThat(titleFor(binding("Doom", null), current("Old"))).contains("{{HAS_GAME ? [[g]] : [[-]]}}");
    }

    @Test
    void sent_neverFails() {
        when(stateRepository.findById(user.getId())).thenThrow(new IllegalStateException("db down"));

        service.sent(user, new PlannedTitle("x", Optional.empty()));
    }

    @Test
    void render_readsTheSharedLanguage_lowercaseAndSingleBracesStayAsTyped() {
        assertThat(StreamTitleService.render("{{GAME}} {{game}} {{ GAME }} {GAME} {{category}} $1 \\{{GAME}}",
                "Doom", "DOOM", Optional.empty(), Optional.empty()))
                .contains("Doom {{game}} Doom {GAME} {{category}} $1 {{GAME}}");
        assertThat(StreamTitleService.render("{{GAME_NAME}} in {{ CATEGORY }}", "Doom", "DOOM",
                Optional.empty(), Optional.empty())).contains("Doom in DOOM");
    }

    @Test
    void render_cutsToTwitchsLimit_andNeverSendsAnEmptyTitle() {
        Optional<String> none = Optional.empty();
        assertThat(StreamTitleService.render("x".repeat(150), "g", "c", none, none))
                .hasValueSatisfying(t -> assertThat(t).hasSize(140));
        assertThat(StreamTitleService.render("  {{GAME}}{{CATEGORY}}  ", null, null, none, none)).isEmpty();
        assertThat(StreamTitleService.render("🎮".repeat(141), "g", "c", none, none))
                .hasValueSatisfying(t -> assertThat(t.codePointCount(0, t.length())).isEqualTo(140));
    }

    @Test
    void cleaned_trims_andKeepsWhatIsNotOursAsTyped() {
        assertThat(StreamTitleService.cleaned("  {{ORIGINAL_TITLE}} | {{game}} | {braces} ok ", TemplateCatalog.TITLE))
                .isEqualTo("{{ORIGINAL_TITLE}} | {{game}} | {braces} ok");
        assertThat(StreamTitleService.cleaned("   ", TemplateCatalog.TITLE)).isNull();
        assertThat(StreamTitleService.cleaned(null, TemplateCatalog.TITLE)).isNull();
        assertThatThrownBy(() -> StreamTitleService.cleaned("x".repeat(141), TemplateCatalog.TITLE))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("400")
                .isNotInstanceOf(TemplateInvalidException.class);
    }

    @Test
    void cleaned_leavesTheVariablesOutOfTheLimit() {
        String template = "x".repeat(130) + " {{GAME}} {{GUEST_STARS}} {{CATEGORY}}";
        assertThat(StreamTitleService.cleaned(template, TemplateCatalog.TITLE)).isEqualTo(template);
        assertThatThrownBy(() -> StreamTitleService.cleaned("{{GAME}}".repeat(63), TemplateCatalog.TITLE))
                .isInstanceOf(ResponseStatusException.class).hasMessageContaining("500");
    }

    private static List<TemplateProblem> refused(String typed, TemplateScope scope) {
        try {
            StreamTitleService.cleaned(typed, scope);
        } catch (TemplateInvalidException e) {
            assertThat(e.problems()).allSatisfy(p -> assertThat(p.path()).isNull());
            return e.problems().stream().map(PathProblem::problem).toList();
        }
        throw new AssertionError("not refused: " + typed);
    }

    @Test
    void cleaned_refusesUnknownVariable_withPosition() {
        // positions are in the text as typed, its leading spaces included
        assertThat(refused("  Live {{ NOPE }} ok", TemplateCatalog.TITLE)).containsExactly(
                new TemplateProblem(TemplateProblem.Code.UNKNOWN_VARIABLE, 7, 10, "NOPE"));
        assertThat(refused("{{ STREAMER }}", TemplateCatalog.TITLE)).extracting(TemplateProblem::code)
                .containsExactly(TemplateProblem.Code.UNKNOWN_VARIABLE);
    }

    @Test
    void cleaned_refusesConditionWithoutExperiment() {
        String typed = "{{HAS_GAME ? [[a]] : [[b]]}}";
        assertThat(refused(typed, TemplateCatalog.title(Set.of()))).extracting(TemplateProblem::code)
                .containsExactly(TemplateProblem.Code.CONDITIONS_DISABLED);
        assertThat(StreamTitleService.cleaned(typed,
                TemplateCatalog.title(Set.of(StreamTitleService.CONDITIONS_KEY)))).isEqualTo(typed);
    }

    @Test
    void cleaned_acceptsGameAlias() {
        TemplateScope plain = TemplateCatalog.title(Set.of());
        assertThat(StreamTitleService.cleaned("{{GAME}} | {{GAME_NAME}} | {{ GAME }}", plain))
                .isEqualTo("{{GAME}} | {{GAME_NAME}} | {{ GAME }}");
    }

    @Test
    void cleaned_aTemplateProblemIsReported_beforeTheLiteralLength() {
        // "{{NOPE}}" would stay as typed (8 characters): the unknown name is what is reported
        assertThat(refused("x".repeat(135) + "{{NOPE}}", TemplateCatalog.TITLE)).extracting(TemplateProblem::code)
                .containsExactly(TemplateProblem.Code.UNKNOWN_VARIABLE);
    }

    @Test
    void titleScope_followsTheMembersExperiments() {
        TemplateScope none = service.titleScope(user);
        assertThat(none.conditionsAllowed()).isFalse();
        assertThat(none.hasVariable("GAME")).isTrue();
        assertThat(none.hasVariable("GUEST_STARS")).isFalse();
        assertThat(none.hasVariable("DROP_NAME")).isFalse();
        verify(dropsGate, never()).isAvailableFor(user);

        when(experimentService.evaluateGate(user, StreamTitleService.CONDITIONS_KEY)).thenReturn(true);
        when(experimentService.evaluateGate(user, StreamTitleService.GUEST_STARS_KEY)).thenReturn(true);
        when(dropsGate.isAvailableFor(user)).thenReturn(true);
        TemplateScope all = service.titleScope(user);
        assertThat(all.conditionsAllowed()).isTrue();
        assertThat(all.hasVariable("@GUEST_STARS")).isTrue();
        assertThat(all.hasCondition("HAS_GUEST_STARS")).isTrue();
        assertThat(all.hasVariable("DROP_NAME")).isTrue();
        assertThat(all.hasCondition("DROP_ENABLED")).isTrue();
    }

    @Test
    void titleScope_dropsOnlyWithTheConditions() {
        when(dropsGate.isAvailableFor(user)).thenReturn(true);
        assertThat(service.titleScope(user).hasVariable("DROP_NAME")).isFalse();
    }

    @Test
    void aStoredTitle_isNeverMeasuredAgainWhenSent() {
        // Saved before the shared language: an unknown name and more than 140 characters of its own; sent, cut
        String stored = "{{STREAMER}} " + "x".repeat(150);
        assertThat(titleFor(binding("Doom", stored), current("Old")))
                .hasValueSatisfying(t -> assertThat(t).startsWith("{{STREAMER}} x").hasSize(StreamTitleService.MAX_LENGTH));
    }

    @Test
    void literalLength_ofALegacyTitle_isCountedAsBefore() {
        // What stays as typed at render (an unknown name, a condition naming one) counts as typed, as it always did
        assertThat(TitleTemplate.literalLength("{{NOPE ? [[a]] : [[b]]}}")).isEqualTo(24);
        assertThat(TitleTemplate.literalLength("{{STREAMER}} ok")).isEqualTo(15);
        assertThat(TitleTemplate.literalLength("{{HAS_GAME ? [[abc]] : [[{{NOPE}}]]}}")).isEqualTo(8);
        assertThat(TitleTemplate.literalLength("{{GAME == \"x\" ? [[ab]] : [[c]]}}")).isEqualTo(2);
        assertThat(TitleTemplate.literalLength("{{NOPE == 1 ? [[ab]] : [[c]]}}")).isEqualTo(30);
    }

    @Test
    void guestStarsInTitleWhenRolledOut() {
        when(experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY)).thenReturn(true);
        when(roster.names(user.getId())).thenReturn(Optional.of("Alice"));
        assertThat(titleFor(binding("Hades", "{{GAME}} {{GUEST_STARS}}"), current("x"))).contains("Hades Alice");
    }

    @Test
    void guestStarMentionsInTitle() {
        when(experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY)).thenReturn(true);
        when(roster.names(user.getId())).thenReturn(Optional.of("Alice"));
        when(roster.mentions(user.getId())).thenReturn(Optional.of("@Alice"));
        assertThat(titleFor(binding("Hades", "{{GAME}} avec {{@GUEST_STARS}}"), current("x")))
                .contains("Hades avec @Alice");
    }

    @Test
    void refreshFollowsTheMentionsToo() {
        when(roster.names(user.getId())).thenReturn(Optional.empty());
        sentNormally("{{TITLE}} | {{@GUEST_STARS}}", "X");

        when(roster.names(user.getId())).thenReturn(Optional.of("A"));
        when(roster.mentions(user.getId())).thenReturn(Optional.of("@A"));
        assertThat(service.guestStarsRefresh(user)).contains("X | @A");
    }

    @Test
    void hasGuestStarsWithTheConditions() {
        when(experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY)).thenReturn(true);
        when(experimentService.isRolledOut(user, StreamTitleService.CONDITIONS_KEY)).thenReturn(true);
        when(roster.names(user.getId())).thenReturn(Optional.of("Alice"));
        String t = "{{GAME}}{{HAS_GUEST_STARS ? [[ avec {{GUEST_STARS}}]] : [[ solo]]}}";
        assertThat(titleFor(binding("Hades", t), current("x"))).contains("Hades avec Alice");
        when(roster.names(user.getId())).thenReturn(Optional.empty());
        assertThat(titleFor(binding("Hades", t), current("x"))).contains("Hades solo");
    }

    @Test
    void guestStarsEmptyOutsideExperiment() {
        when(roster.names(user.getId())).thenReturn(Optional.of("Alice"));
        assertThat(titleFor(binding("Hades", "{{GAME}} {{GUEST_STARS}}"), current("x"))).contains("Hades");
        verify(roster, org.mockito.Mockito.never()).names(any());
    }

    /** A title sent normally with the guests experiment on: {@code template} for Hades, {@code before} on Twitch. */
    private void sentNormally(String template, String before) {
        when(experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY)).thenReturn(true);
        PlannedTitle planned = service.titleFor(user, settings, binding("Hades", template), false, current(before))
                .orElseThrow();
        service.sent(user, planned);
    }

    @Test
    void refreshKeepsFrozenTitle() {
        when(roster.names(user.getId())).thenReturn(Optional.empty());
        sentNormally("{{TITLE}} | {{GUEST_STARS}}", "X");

        when(roster.names(user.getId())).thenReturn(Optional.of("A"));
        assertThat(service.guestStarsRefresh(user)).contains("X | A");
        when(roster.names(user.getId())).thenReturn(Optional.of("A, B"));
        assertThat(service.guestStarsRefresh(user)).as("no piling up").contains("X | A, B");
    }

    @Test
    void refreshDoesNotPushNewDrop() {
        when(experimentService.isRolledOut(user, StreamTitleService.CONDITIONS_KEY)).thenReturn(true);
        when(dropsGate.isAvailableReadOnly(user)).thenReturn(true);
        sentNormally("{{DROP_ENABLED ? [[[Drops] ]] : [[]]}}{{GAME}} {{GUEST_STARS}}", "X");

        user.setTwitchId("42");
        when(dropsCatalog.runningFor(any(), any())).thenReturn(java.util.List.of(new fr.enimaloc.catapult.service.drops.DropCampaign(
                "c", "S", null, "Hades", java.time.Instant.now(), java.time.Instant.now().plusSeconds(3600),
                "https://example.test", null, false, java.util.Set.of())));
        when(roster.names(user.getId())).thenReturn(Optional.of("A"));
        assertThat(service.guestStarsRefresh(user)).contains("Hades A");
    }

    @Test
    void noRefreshWithoutLastRender() {
        when(experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY)).thenReturn(true);
        when(roster.names(user.getId())).thenReturn(Optional.of("A"));
        assertThat(service.guestStarsRefresh(user)).isEmpty();
    }

    @Test
    void noRefreshOutsideTheExperiment() {
        sentNormally("{{GAME}} {{GUEST_STARS}}", "X");
        when(experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY)).thenReturn(false);
        assertThat(service.guestStarsRefresh(user)).isEmpty();
    }

    @Test
    void aPlannedTitleNeverSent_isNotRemembered() {
        when(experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY)).thenReturn(true);
        service.titleFor(user, settings, binding("Hades", "{{GAME}} {{GUEST_STARS}}"), false, current("X"));
        assertThat(service.guestStarsRefresh(user)).isEmpty();
    }

    @Test
    void sentRefresh_movesTheLastSentTitle_only() {
        remembered("Chill night", "Chill night — Doom");

        service.sentRefresh(user, "Chill night — Doom avec A");

        ArgumentCaptor<StreamTitleState> saved = ArgumentCaptor.forClass(StreamTitleState.class);
        verify(stateRepository).save(saved.capture());
        assertThat(saved.getValue().getOriginalTitle()).isEqualTo("Chill night");
        assertThat(saved.getValue().getLastSentTitle()).isEqualTo("Chill night — Doom avec A");
        assertThat(service.lastSentTitle(user)).contains("Chill night — Doom avec A");
    }

    @Test
    void guestStarsEmptyOnceTheConsentIsGone() {
        when(experimentService.isRolledOut(user, StreamTitleService.GUEST_STARS_KEY)).thenReturn(true);
        when(roster.names(user.getId())).thenReturn(Optional.of("Alice"));
        sentNormally("{{GAME}} {{GUEST_STARS}}", "X");

        when(consent.hasScope(user)).thenReturn(false);

        assertThat(titleFor(binding("Hades", "{{GAME}} {{GUEST_STARS}}"), current("x"))).contains("Hades");
        assertThat(service.guestStarsRefresh(user)).isEmpty();
    }

    @Test
    void exclusively_oneTitleSendAtATimePerChannel() throws Exception {
        java.util.concurrent.CountDownLatch inside = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.atomic.AtomicBoolean secondRan = new java.util.concurrent.atomic.AtomicBoolean();
        Thread first = Thread.ofVirtual().start(() -> TitleSendLocks.exclusively(user.getId(), () -> {
            inside.countDown();
            try { release.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            return null;
        }));
        inside.await();
        Thread second = Thread.ofVirtual().start(() -> TitleSendLocks.exclusively(user.getId(), () -> {
            secondRan.set(true);
            return null;
        }));
        Thread.sleep(100);
        assertThat(secondRan).as("waits for the first").isFalse();
        assertThat(TitleSendLocks.exclusively(UUID.randomUUID(), () -> "other")).as("another channel isn't held")
                .isEqualTo("other");
        release.countDown();
        first.join();
        second.join();
        assertThat(secondRan).isTrue();
    }
}
