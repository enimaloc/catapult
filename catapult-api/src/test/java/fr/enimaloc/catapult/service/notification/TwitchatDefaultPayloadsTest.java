package fr.enimaloc.catapult.service.notification;

import fr.enimaloc.catapult.common.dto.twitchat.TwitchatActionType;
import fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType;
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
    void categoryChangedByCatapult_matchesCurrentHardcodedCopy() {
        var payload = TwitchatDefaultPayloads.DEFAULTS.get(TwitchatNotificationEventType.CATEGORY_CHANGED_BY_CATAPULT);

        assertThat(payload.message()).isEqualTo("Catapult a changé la catégorie en {{gameName}}.");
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

        assertThat(payload.message()).isEqualTo("Pendant sa session de stream, {{raider}} a joué à :\n{{games}}");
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

        assertThat(achievement.message()).isEqualTo("{{achievementName}} débloqué sur {{gameName}} !");
        assertThat(stat.message()).isEqualTo("{{statName}} : {{oldValue}} → {{newValue}}");
        assertThat(threshold.message()).isEqualTo("{{statName}} a passé {{threshold}} ({{newValue}})");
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
                .isEqualTo("{{summary}} sur {{gameName}}");
        assertThat(TwitchatEventDefaults.SEEDED).doesNotContain(TwitchatNotificationEventType.MATCH_ENDED);
    }
}
