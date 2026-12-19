package fr.enimaloc.catapult.service;

import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.common.template.VariableDef;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class MemberTemplateScopesTest {

    private static final List<String> SUBSCRIBABLE = List.of("category.changed_by_catapult",
            "category.changed_manually", "stream.started", "bot.enabled", "bot.disabled", "game.none_detected",
            "raid.received_from_member");

    static UserSettingsDto settings(Boolean conditions, Boolean drops, String guestStars) {
        return settings(conditions, drops, guestStars, null);
    }

    static UserSettingsDto settings(Boolean conditions, Boolean drops, String guestStars, Set<String> eventExperiments) {
        return new UserSettingsDto(false, Set.of(), null, null, Set.of(), false, false, false, null, null, Set.of(),
                List.of(), false, Set.of(), List.of(), null, false, List.of(), List.of(), true, null, true, null, null,
                false, conditions, drops, guestStars, eventExperiments);
    }

    private static List<String> names(List<VariableDef> defs) {
        return defs.stream().map(VariableDef::name).toList();
    }

    @Test
    void title_isTheApisTitleScope_forTheSameExperiments() {
        TemplateScope everything = MemberTemplateScopes.title(settings(true, true, "READY"));
        assertThat(everything.conditionsAllowed()).isTrue();
        assertThat(names(everything.variables())).contains("GAME_NAME", "DROP_NAME", "GUEST_STARS", "@GUEST_STARS")
                .doesNotContain("CHANNEL", "BASE_URL");
        assertThat(names(everything.conditions())).contains("DROP_ENABLED", "HAS_GUEST_STARS", "IS_MATURE");

        TemplateScope plain = MemberTemplateScopes.title(settings(null, null, null));
        assertThat(plain).isEqualTo(TemplateCatalog.title(Set.of()));
        assertThat(plain.conditionsAllowed()).isFalse();
        assertThat(names(plain.variables())).contains("GAME_NAME", "ORIGINAL_TITLE")
                .doesNotContain("DROP_NAME", "GUEST_STARS");

        assertThat(MemberTemplateScopes.title(null)).isEqualTo(plain);
        assertThat(MemberTemplateScopes.titleExperiments(settings(false, false, "NEEDS_CONSENT")))
                .containsExactly(TemplateCatalog.GUEST_STARS_EXPERIMENT);
    }

    @Test
    void eventScopes_keepTheStreamsGatedVariables_forTheirExperimentsOnly() {
        Set<String> none = MemberTemplateScopes.eventExperiments(settings(true, true, "READY", Set.of()));
        assertThat(none).isEmpty();
        assertThat(MemberTemplateScopes.eventExperiments(null)).isEmpty();
        assertThat(MemberTemplateScopes.eventExperiments(settings(true, true, "READY"))).isEmpty();
        Set<String> all = MemberTemplateScopes.eventExperiments(settings(null, null, null,
                Set.of(TemplateCatalog.DROPS_EXPERIMENT, TemplateCatalog.GUEST_STARS_EXPERIMENT)));
        assertThat(all).containsExactlyInAnyOrder(TemplateCatalog.DROPS_EXPERIMENT,
                TemplateCatalog.GUEST_STARS_EXPERIMENT);

        assertThat(names(MemberTemplateScopes.twitchat("RAIDED_BY_MEMBER", none).variables()))
                .contains("RAIDER", "CHANNEL", "BASE_URL", "GAME_NAME").doesNotContain("GUEST_STARS");
        assertThat(names(MemberTemplateScopes.twitchat("RAIDED_BY_MEMBER", all).variables()))
                .contains("GUEST_STARS", "DROP_NAME");
        assertThat(names(MemberTemplateScopes.event("stream.started", none).variables())).contains("CHANNEL");
    }

    /**
     * The event messages read the drops and the guests under catapult-api's own event experiments: a member with the
     * drops but without the title's conditions (nor the title) still writes them in Twitchat and Discord.
     */
    @Test
    void eventScopes_followTheEventExperiments_notTheTitles() {
        UserSettingsDto dropsOnly = settings(false, false, null, Set.of(TemplateCatalog.DROPS_EXPERIMENT));
        Set<String> open = MemberTemplateScopes.eventExperiments(dropsOnly);

        assertThat(open).containsExactly(TemplateCatalog.DROPS_EXPERIMENT);
        assertThat(names(MemberTemplateScopes.twitchat("ACHIEVEMENT_UNLOCKED", open).variables())).contains("DROP_NAME",
                "DROP_END").doesNotContain("GUEST_STARS");
        assertThat(names(MemberTemplateScopes.twitchat("ACHIEVEMENT_UNLOCKED", open).conditions()))
                .contains("DROP_ENABLED");
        assertThat(names(MemberTemplateScopes.discordBase(SUBSCRIBABLE, open).variables())).contains("DROP_NAME");
        assertThat(names(MemberTemplateScopes.discordAll(open).variables())).contains("DROP_NAME");
        // the title keeps its own: no drops without its conditions
        assertThat(names(MemberTemplateScopes.title(dropsOnly).variables())).doesNotContain("DROP_NAME");

        UserSettingsDto guestsOnly = settings(null, null, null, Set.of(TemplateCatalog.GUEST_STARS_EXPERIMENT));
        Set<String> guests = MemberTemplateScopes.eventExperiments(guestsOnly);
        assertThat(names(MemberTemplateScopes.twitchat("ACHIEVEMENT_UNLOCKED", guests).variables()))
                .contains("GUEST_STARS", "@GUEST_STARS").doesNotContain("DROP_NAME");
        assertThat(names(MemberTemplateScopes.event("stream.started", guests).variables())).contains("GUEST_STARS");
        assertThat(names(MemberTemplateScopes.title(guestsOnly).variables())).doesNotContain("GUEST_STARS");
    }

    @Test
    void discord_baseIsEveryGameEvent_allIsEveryEvent() {
        TemplateScope base = MemberTemplateScopes.discordBase(SUBSCRIBABLE, Set.of());
        assertThat(names(base.variables())).contains("ACHIEVEMENT_NAME", "KILLS", "LP_DELTA", "CHANNEL")
                .doesNotContain("RAIDER", "PREVIOUS_GAME_NAME", "NOTIFICATION_TITLE", "GUEST_STARS");
        assertThat(base.conditionsAllowed()).isTrue();

        TemplateScope all = MemberTemplateScopes.discordAll(Set.of());
        assertThat(names(all.variables())).contains("ACHIEVEMENT_NAME", "RAIDER", "PREVIOUS_GAME_NAME")
                .doesNotContain("NOTIFICATION_TITLE", "DROP_NAME");

        // told no subscribable event at all, every event is a game event's
        assertThat(names(MemberTemplateScopes.discordBase(List.of(), Set.of()).variables())).contains("RAIDER");
        // told every event is subscribable, there is no game event: every event's then
        List<String> everyEvent = fr.enimaloc.catapult.common.template.TemplateCatalog.allEvents().stream()
                .map(scope -> scope.id().substring("event:".length())).toList();
        assertThat(MemberTemplateScopes.discordBase(everyEvent, Set.of())).isEqualTo(all);
    }
}
