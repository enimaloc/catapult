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
        return new UserSettingsDto(false, Set.of(), null, null, Set.of(), false, false, false, null, null, Set.of(),
                List.of(), false, Set.of(), List.of(), null, false, List.of(), List.of(), true, null, true, null, null,
                false, conditions, drops, guestStars);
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
        Set<String> none = MemberTemplateScopes.eventExperiments(settings(true, false, null));
        assertThat(none).isEmpty();
        assertThat(MemberTemplateScopes.eventExperiments(null)).isEmpty();
        Set<String> all = MemberTemplateScopes.eventExperiments(settings(true, true, "READY"));
        assertThat(all).containsExactlyInAnyOrder(TemplateCatalog.DROPS_EXPERIMENT,
                TemplateCatalog.GUEST_STARS_EXPERIMENT);

        assertThat(names(MemberTemplateScopes.twitchat("RAIDED_BY_MEMBER", none).variables()))
                .contains("RAIDER", "CHANNEL", "BASE_URL", "GAME_NAME").doesNotContain("GUEST_STARS");
        assertThat(names(MemberTemplateScopes.twitchat("RAIDED_BY_MEMBER", all).variables()))
                .contains("GUEST_STARS", "DROP_NAME");
        assertThat(names(MemberTemplateScopes.event("stream.started", none).variables())).contains("CHANNEL");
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
