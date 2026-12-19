package fr.enimaloc.catapult.common.template;

import fr.enimaloc.catapult.common.dto.twitchat.TwitchatEvents;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TemplateCatalogTest {

    private static final List<String> STREAM_VARIABLES = List.of("GAME_NAME", "CATEGORY", "TITLE", "ORIGINAL_TITLE",
            "DROP_NAME", "DROP_END", "GUEST_STARS", "@GUEST_STARS");
    private static final List<String> STREAM_CONDITIONS = List.of("DROP_ENABLED", "HAS_GAME", "IS_CUSTOM",
            "IS_INCOMPLETE", "IS_NO_GAME", "HAS_TW", "IS_MATURE", "HAS_GUEST_STARS");

    private static List<String> names(List<VariableDef> defs) {
        return defs.stream().map(VariableDef::name).toList();
    }

    private static Stream<TemplateScope> everyEventScope() {
        return TemplateCatalog.allTwitchatEvents().stream();
    }

    @Test
    void everyEventHasStreamVariables_andChannelBaseUrl() {
        assertThat(TemplateCatalog.allEvents()).isNotEmpty();
        everyEventScope().forEach(scope -> {
            assertThat(names(scope.variables())).as(scope.id())
                    .containsAll(STREAM_VARIABLES).contains("CHANNEL", "BASE_URL");
            assertThat(names(scope.conditions())).as(scope.id()).containsExactlyInAnyOrderElementsOf(STREAM_CONDITIONS);
            assertThat(scope.conditionsAllowed()).as(scope.id()).isTrue();
            assertThat(scope.id()).startsWith("event:");
        });
    }

    @Test
    void titleHasNoChannelOrBaseUrl() {
        assertThat(TemplateCatalog.TITLE.id()).isEqualTo("title");
        assertThat(names(TemplateCatalog.TITLE.variables())).containsExactlyElementsOf(STREAM_VARIABLES);
        assertThat(names(TemplateCatalog.TITLE.conditions())).containsExactlyElementsOf(STREAM_CONDITIONS);
        assertThat(TemplateCatalog.TITLE.hasVariable("CHANNEL")).isFalse();
        assertThat(TemplateCatalog.TITLE.hasVariable("BASE_URL")).isFalse();
        // GAME is the alias of GAME_NAME
        assertThat(TemplateCatalog.TITLE.hasVariable("GAME")).isTrue();
    }

    @Test
    void notificationVariablesAreRenamed() {
        TemplateScope notification = TemplateCatalog.eventForTwitchat("NOTIFICATION");
        assertThat(notification.id()).isEqualTo("event:notification");
        assertThat(names(notification.variables())).contains("NOTIFICATION_TITLE", "NOTIFICATION_BODY",
                "NOTIFICATION_URL", "NOTIFICATION_LABEL");
        // A scope is the stream variables, CHANNEL, BASE_URL and the event's own: a clash would show twice
        everyEventScope().forEach(scope -> assertThat(names(scope.variables())).as(scope.id())
                .doesNotHaveDuplicates()
                .allMatch(name -> name.matches("[A-Z][A-Z0-9_]*|@GUEST_STARS"))
                .doesNotContainAnyElementsOf(STREAM_CONDITIONS));
        // Discord has no notification event
        assertThat(TemplateCatalog.allEvents()).noneMatch(scope -> scope.hasVariable("NOTIFICATION_TITLE"));
    }

    @Test
    void legacyNamesCoverEveryOldVariable() {
        // TwitchatEvents.VARIABLES (with baseUrl and channel), GameEventVariables and WebhookBodies.variables()
        // as they were before the shared language
        List<String> old = List.of("baseUrl", "channel", "gameName", "previousGameName", "title", "body", "ctaUrl",
                "ctaLabel", "raider", "games", "sessionDuration", "provider", "achievementName",
                "achievementDescription", "rarity", "points", "statName", "oldValue", "newValue", "threshold",
                "result", "summary", "champion", "kda", "lpDelta", "map", "score", "eloDelta", "pp", "accuracy",
                "rank", "opponent", "ratingDelta", "kills", "deaths", "assists", "mvps", "mode", "hero", "weapon",
                "headshot", "roundKill", "streak", "round", "label", "reason", "byMember", "by", "side", "against",
                "teammate", "level", "ultimate", "item", "team", "snatched", "from", "amount", "building",
                "premiumHint");
        assertThat(TemplateCatalog.LEGACY_EVENT_NAMES).containsOnlyKeys(old);
        old.forEach(name -> assertThat(everyEventScope().anyMatch(scope ->
                scope.hasVariable(TemplateCatalog.LEGACY_EVENT_NAMES.get(name)))).as(name).isTrue());
        assertThat(TemplateCatalog.LEGACY_EVENT_NAMES).containsEntry("lpDelta", "LP_DELTA")
                .containsEntry("previousGameName", "PREVIOUS_GAME_NAME").containsEntry("byMember", "BY_MEMBER")
                .containsEntry("title", "NOTIFICATION_TITLE").containsEntry("body", "NOTIFICATION_BODY")
                .containsEntry("ctaUrl", "NOTIFICATION_URL").containsEntry("ctaLabel", "NOTIFICATION_LABEL")
                .containsEntry("baseUrl", "BASE_URL").containsEntry("channel", "CHANNEL");

        assertThat(TemplateCatalog.LEGACY_TITLE_NAMES).containsExactlyInAnyOrder("GAME", "CATEGORY", "TITLE",
                "ORIGINAL_TITLE", "DROP_NAME", "DROP_END", "GUEST_STARS", "@GUEST_STARS");
        TemplateCatalog.LEGACY_TITLE_NAMES.forEach(name ->
                assertThat(TemplateCatalog.TITLE.hasVariable(name)).as(name).isTrue());
    }

    @Test
    void eventsHaveTodaysVariables() {
        assertThat(names(TemplateCatalog.event("match.ended").variables())).containsSubsequence("PROVIDER", "RESULT",
                "SUMMARY", "CHAMPION", "KDA", "LP_DELTA", "MAP", "SCORE", "ELO_DELTA", "PP", "ACCURACY", "RANK",
                "OPPONENT", "RATING_DELTA", "KILLS", "DEATHS", "ASSISTS", "MVPS", "MODE", "HERO");
        assertThat(names(TemplateCatalog.event("kill.scored").variables())).containsSubsequence("PROVIDER",
                "SUMMARY", "WEAPON", "HEADSHOT", "ROUND_KILL", "STREAK");
        assertThat(names(TemplateCatalog.event("buyback.used").variables())).endsWith("PROVIDER", "SUMMARY");
        assertThat(names(TemplateCatalog.event("stream.started").variables())).endsWith("CHANNEL", "BASE_URL");
        assertThat(TemplateCatalog.event("match.ended").id()).isEqualTo("event:match.ended");
        assertThat(TemplateCatalog.eventForTwitchat("STAT_CHANGED").id()).isEqualTo("event:stats.changed");
        assertThat(TemplateCatalog.eventForTwitchat("MATCH_ENDED")).isEqualTo(TemplateCatalog.event("match.ended"));
        assertThatThrownBy(() -> TemplateCatalog.event("nope")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TemplateCatalog.eventForTwitchat("NOPE"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void everyTwitchatEventHasAScope() {
        TwitchatEvents.ALL.forEach(key -> assertThat(TemplateCatalog.eventForTwitchat(key)).as(key).isNotNull());
        // every scope but the notification and the raid from outside Catapult (Twitchat's only) is an outbound event
        assertThat(TemplateCatalog.allEvents()).hasSize(TwitchatEvents.ALL.size() - 2);
    }

    @Test
    void theRaidFromOutsideCatapult_isATwitchatOnlyEventWithItsOwnVariables() {
        TemplateScope scope = TemplateCatalog.eventForTwitchat("RAIDED_BY_EXTERNAL");

        assertThat(names(scope.variables())).endsWith("CHANNEL", "BASE_URL", "RAIDER", "GAMES", "SESSION_DURATION",
                "PREMIUM_HINT");
        assertThat(TemplateCatalog.ownVariables("RAIDED_BY_EXTERNAL"))
                .containsExactly("RAIDER", "GAMES", "SESSION_DURATION", "PREMIUM_HINT");
        assertThat(TemplateCatalog.allEvents()).doesNotContain(scope);
        assertThat(TemplateCatalog.LEGACY_EVENT_NAMES).containsEntry("premiumHint", "PREMIUM_HINT");
    }

    @Test
    void descriptionKeysFollowTheName() {
        everyEventScope().forEach(scope -> {
            scope.variables().forEach(def ->
                    assertThat(def.descriptionKey()).isEqualTo("template.var." + def.name()));
            scope.conditions().forEach(def ->
                    assertThat(def.descriptionKey()).isEqualTo("template.cond." + def.name()));
        });
        TemplateCatalog.TITLE.variables().forEach(def -> assertThat(def.example()).as(def.name()).isNotBlank());
    }

    @Test
    void unionKeepsEveryVariableOnce() {
        TemplateScope union = TemplateScope.union(TemplateCatalog.event("match.ended"),
                TemplateCatalog.event("kill.scored"), TemplateCatalog.event("match.ended"));
        assertThat(names(union.variables())).doesNotHaveDuplicates().contains("KDA", "WEAPON", "GAME_NAME", "CHANNEL");
        assertThat(names(union.conditions())).doesNotHaveDuplicates().hasSize(STREAM_CONDITIONS.size());
        assertThat(union.conditionsAllowed()).isTrue();
        assertThat(TemplateScope.union(TemplateCatalog.TITLE)).isEqualTo(TemplateCatalog.TITLE);
        assertThat(TemplateScope.union(TemplateCatalog.TITLE.withConditions(false), TemplateCatalog.TITLE)
                .conditionsAllowed()).isFalse();
        assertThatThrownBy(TemplateScope::union).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void forExperiments_dropsGated() {
        TemplateScope none = TemplateCatalog.TITLE.forExperiments(Set.of());
        assertThat(names(none.variables())).containsExactly("GAME_NAME", "CATEGORY", "TITLE", "ORIGINAL_TITLE");
        assertThat(names(none.conditions())).doesNotContain("DROP_ENABLED", "HAS_GUEST_STARS").contains("HAS_GAME");

        TemplateScope drops = TemplateCatalog.event("match.ended")
                .forExperiments(Set.of(TemplateCatalog.DROPS_EXPERIMENT));
        assertThat(names(drops.variables())).contains("DROP_NAME", "DROP_END", "KDA").doesNotContain("GUEST_STARS");
        assertThat(names(drops.conditions())).contains("DROP_ENABLED").doesNotContain("HAS_GUEST_STARS");

        TemplateScope guests = TemplateCatalog.TITLE.forExperiments(Set.of(TemplateCatalog.GUEST_STARS_EXPERIMENT));
        assertThat(names(guests.variables())).contains("GUEST_STARS", "@GUEST_STARS").doesNotContain("DROP_NAME");
        assertThat(TemplateCatalog.DROPS_EXPERIMENT).isEqualTo("drops");
        assertThat(TemplateCatalog.GUEST_STARS_EXPERIMENT).isEqualTo("stream.title.guest_stars");
    }

    @Test
    void title_followsTheConditionsExperiment() {
        String conditions = TemplateCatalog.TITLE_CONDITIONS_EXPERIMENT;
        assertThat(conditions).isEqualTo("stream.title.conditions");
        assertThat(TemplateCatalog.title(Set.of()).conditionsAllowed()).isFalse();
        assertThat(TemplateCatalog.title(Set.of(conditions)).conditionsAllowed()).isTrue();
        // the title reads the drops only with its conditions, as before
        assertThat(TemplateCatalog.title(Set.of(TemplateCatalog.DROPS_EXPERIMENT)).hasVariable("DROP_NAME")).isFalse();
        assertThat(TemplateCatalog.title(Set.of(TemplateCatalog.DROPS_EXPERIMENT, conditions)).hasVariable("DROP_NAME"))
                .isTrue();
        assertThat(TemplateCatalog.title(Set.of(TemplateCatalog.GUEST_STARS_EXPERIMENT)).hasVariable("GUEST_STARS"))
                .isTrue();
    }
}
