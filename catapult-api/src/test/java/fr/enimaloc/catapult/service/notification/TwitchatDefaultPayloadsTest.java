package fr.enimaloc.catapult.service.notification;

import fr.enimaloc.catapult.common.dto.twitchat.TwitchatActionType;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
import fr.enimaloc.catapult.common.template.Template;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TwitchatDefaultPayloadsTest {

    @Test
    void defaults_coverAllFiveEventTypes() {
        assertThat(TwitchatDefaultPayloads.DEFAULTS.keySet())
                .containsExactlyInAnyOrder(TwitchatNotificationEventType.values());
    }

    @Test
    void everyDefaultMessage_isValidInItsEventsScope_withTheNewNames() {
        TwitchatDefaultPayloads.DEFAULTS.forEach((type, payload) -> assertThat(
                Template.check(payload.message(), TemplateCatalog.eventForTwitchat(type.name())))
                .as(type.name()).isEmpty());
        assertThat(TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.NOTIFICATION).message())
                .isEqualTo("[Catapult] {{NOTIFICATION_TITLE}} — {{NOTIFICATION_BODY}} {{NOTIFICATION_URL}}");
        assertThat(TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.KILL_SCORED).message())
                .isEqualTo("{{SUMMARY}} sur {{GAME_NAME}}");
    }

    @Test
    void categoryChangedByCatapult_matchesCurrentHardcodedCopy() {
        var payload = TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.CATEGORY_CHANGED_BY_CATAPULT);

        assertThat(payload.message()).isEqualTo("Catapult a changé la catégorie en {{GAME_NAME}}.");
        assertThat(payload.icon()).isEqualTo("change");
        assertThat(payload.authorName()).isEqualTo("Catapult");
        assertThat(payload.actions().get(TwitchatActionType.REVERT_CATEGORY).label()).isEqualTo("Revert");
        assertThat(payload.actions().get(TwitchatActionType.DISABLE_BOT).theme()).isEqualTo("alert");
    }

    @Test
    void botEnabled_matchesCurrentHardcodedCopy() {
        var payload = TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.BOT_ENABLED);

        assertThat(payload.message()).isEqualTo("Le bot a été activé.");
        assertThat(payload.icon()).isEqualTo("online");
        assertThat(payload.actions().get(TwitchatActionType.DISABLE_BOT).theme()).isEqualTo("secondary");
    }

    @Test
    void raidedByMember_isAMessageWithoutAction_withAnIconTwitchatKnows() {
        var payload = TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.RAIDED_BY_MEMBER);

        assertThat(payload.message()).isEqualTo("Pendant sa session de stream, {{RAIDER}} a joué à :\n{{GAMES}}");
        assertThat(payload.style()).isEqualTo("message");
        assertThat(payload.icon()).isEqualTo("raid");
        assertThat(payload.authorName()).isEqualTo("Catapult");
        assertThat(payload.actions()).isEmpty();
    }

    @Test
    void raidedByExternal_isAnApproximateMessageWithoutAction() {
        var payload = TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.RAIDED_BY_EXTERNAL);

        assertThat(payload.message()).isEqualTo("Pendant sa session de stream, {{RAIDER}} a joué à :\n{{GAMES}}\nDonnées approximatives : {{RAIDER}} n'utilise pas Catapult, propose-lui d'essayer ! {{PREMIUM_HINT}}");
        assertThat(payload.style()).isEqualTo("message");
        assertThat(payload.icon()).isEqualTo("raid");
        assertThat(payload.authorName()).isEqualTo("Catapult");
        assertThat(payload.actions()).isEmpty();
    }

    @Test
    void gameEvents_haveFrenchDefaultsWithoutAction() {
        var achievement = TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.ACHIEVEMENT_UNLOCKED);
        var stat = TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.STAT_CHANGED);
        var threshold = TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.STAT_THRESHOLD_CROSSED);

        assertThat(achievement.message()).isEqualTo("{{ACHIEVEMENT_NAME}} débloqué sur {{GAME_NAME}} !");
        assertThat(stat.message()).isEqualTo("{{STAT_NAME}} : {{OLD_VALUE}} → {{NEW_VALUE}}");
        assertThat(threshold.message()).isEqualTo("{{STAT_NAME}} a passé {{THRESHOLD}} ({{NEW_VALUE}})");
        assertThat(List.of(achievement, stat, threshold)).allSatisfy(payload -> {
            assertThat(payload.authorName()).isEqualTo("Catapult");
            assertThat(payload.actions()).isEmpty();
        });
    }

    @Test
    void gameEvents_areNotSeeded() {
        assertThat(TwitchatEventDefaults.SEEDED).doesNotContain(TwitchatNotificationEventType.ACHIEVEMENT_UNLOCKED,
                TwitchatNotificationEventType.STAT_CHANGED, TwitchatNotificationEventType.STAT_THRESHOLD_CROSSED);
    }

    @Test
    void matchEnded_hasADefaultMessageAndIsNotSeededForNewMembers() {
        assertThat(TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.MATCH_ENDED).message())
                .isEqualTo("{{SUMMARY}} sur {{GAME_NAME}}");
        assertThat(TwitchatEventDefaults.SEEDED).doesNotContain(TwitchatNotificationEventType.MATCH_ENDED);
    }
}
