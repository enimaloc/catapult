package fr.enimaloc.catapult.service.notification;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.CATEGORY_CHANGED_BY_CATAPULT;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NO_GAME_DETECTED;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.NOTIFICATION;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.RAIDED_BY_EXTERNAL;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.RAIDED_BY_MEMBER;
import static fr.enimaloc.catapult.domain.twitchat.TwitchatNotificationEventType.STREAM_STARTED;
import static org.assertj.core.api.Assertions.assertThat;

class TwitchatEventDefaultsTest {

    @Test
    void seedsEveryHistoricalEvent_notificationsAndRaids_butNotNoGameDetected() {
        assertThat(TwitchatEventDefaults.SEEDED).hasSize(8).contains(NOTIFICATION, RAIDED_BY_MEMBER, RAIDED_BY_EXTERNAL)
                .doesNotContain(NO_GAME_DETECTED);
    }

    /** The raider's games, one per line, without any button. */
    @Test
    void raidedByMemberChatMessage_listsTheRaidersGames() {
        assertThat(TwitchatEventDefaults.chatMessage(RAIDED_BY_MEMBER)).isEqualTo(Map.of(
                "message", "Pendant sa session de stream, {{RAIDER}} a joué à :\n{{GAMES}}",
                "style", "message",
                "icon", "raid",
                "user", Map.of("name", "Catapult"),
                "actions", List.of()));
    }

    @Test
    void raidedByExternalChatMessage_warnsTheDataIsApproximate() {
        assertThat(TwitchatEventDefaults.chatMessage(RAIDED_BY_EXTERNAL)).isEqualTo(Map.of(
                "message", "Pendant sa session de stream, {{RAIDER}} a joué à :\n{{GAMES}}\nDonnées approximatives : {{RAIDER}} n'utilise pas Catapult, propose-lui d'essayer ! {{PREMIUM_HINT}}",
                "style", "message",
                "icon", "raid",
                "user", Map.of("name", "Catapult"),
                "actions", List.of()));
    }

    /** Only sent to members who opted in to Twitchat: it shows the notification, its call to action as a link. */
    @Test
    void notificationChatMessage_showsTitleBodyAndLink() {
        assertThat(TwitchatEventDefaults.chatMessage(NOTIFICATION)).isEqualTo(Map.of(
                "message", "[Catapult] {{NOTIFICATION_TITLE}} — {{NOTIFICATION_BODY}} {{NOTIFICATION_URL}}",
                "style", "message",
                "icon", "info",
                "user", Map.of("name", "Catapult"),
                "actions", List.of()));
    }

    @Test
    void defaultChatMessage_matchesTheFormerHardcodedNotification() {
        assertThat(TwitchatEventDefaults.chatMessage(CATEGORY_CHANGED_BY_CATAPULT)).isEqualTo(Map.of(
                "message", "Catapult a changé la catégorie en {{GAME_NAME}}.",
                "style", "message",
                "icon", "change",
                "user", Map.of("name", "Catapult"),
                "actions", List.of(
                        Map.of("label", "Revert", "actionType", "url", "theme", "secondary",
                                "url", "{{BASE_URL}}/widget/twitchat/action/{{action:REVERT_CATEGORY}}"),
                        Map.of("label", "Désactiver le bot", "actionType", "url", "theme", "alert",
                                "url", "{{BASE_URL}}/widget/twitchat/action/{{action:DISABLE_BOT}}"))));
    }

    @Test
    void legacyPreset_keepsItsValues_andMovesTheAuthorUnderUser() {
        Map<String, Object> converted = TwitchatEventDefaults.fromLegacyPreset(STREAM_STARTED, Map.of(
                "message", "On est en live !", "icon", "", "authorName", "Bot",
                "actions", List.of(Map.of("label", "Stop", "actionType", "message", "message", "/off {{action:DISABLE_BOT}}"))));

        assertThat(converted).isEqualTo(Map.of(
                "message", "On est en live !", "style", "message", "icon", "live",
                "user", Map.of("name", "Bot"),
                "actions", List.of(Map.of("label", "Stop", "actionType", "message", "message", "/off {{action:DISABLE_BOT}}"))));
    }

    @Test
    void legacyPresetWithoutActions_getsTheDefaultButtons() {
        Map<String, Object> converted = TwitchatEventDefaults.fromLegacyPreset(STREAM_STARTED, Map.of("message", "Live"));
        assertThat(converted.get("actions")).isEqualTo(TwitchatEventDefaults.chatMessage(STREAM_STARTED).get("actions"));
    }
}
