package fr.enimaloc.catapult.common.dto.twitchat;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TwitchatEventsTest {

    @Test
    void everyEventHasActionsAndVariables() {
        assertThat(TwitchatEvents.ACTIONS.keySet()).containsExactlyInAnyOrderElementsOf(TwitchatEvents.ALL);
        assertThat(TwitchatEvents.VARIABLES.keySet()).containsExactlyInAnyOrderElementsOf(TwitchatEvents.ALL);
    }

    @Test
    void gameEventsOfferTheirVariables() {
        assertThat(TwitchatEvents.ALL).contains("ACHIEVEMENT_UNLOCKED", "STAT_CHANGED", "STAT_THRESHOLD_CROSSED");
        assertThat(TwitchatEvents.VARIABLES.get("ACHIEVEMENT_UNLOCKED")).containsExactly("PROVIDER",
                "ACHIEVEMENT_NAME", "ACHIEVEMENT_DESCRIPTION", "RARITY", "POINTS");
        assertThat(TwitchatEvents.VARIABLES.get("STAT_CHANGED")).containsExactly("PROVIDER", "STAT_NAME",
                "OLD_VALUE", "NEW_VALUE");
        assertThat(TwitchatEvents.VARIABLES.get("STAT_THRESHOLD_CROSSED")).containsExactly("PROVIDER",
                "STAT_NAME", "OLD_VALUE", "NEW_VALUE", "THRESHOLD");
        assertThat(TwitchatEvents.ACTIONS.get("STAT_CHANGED")).isEmpty();
    }

    @Test
    void matchEndedOffersTheMatchVariables() {
        assertThat(TwitchatEvents.ALL).contains("MATCH_ENDED");
        assertThat(TwitchatEvents.VARIABLES.get("MATCH_ENDED")).containsExactly("PROVIDER", "RESULT",
                "SUMMARY", "CHAMPION", "KDA", "LP_DELTA", "MAP", "SCORE", "ELO_DELTA", "PP", "ACCURACY", "RANK",
                "OPPONENT", "RATING_DELTA", "KILLS", "DEATHS", "ASSISTS", "MVPS", "MODE", "HERO");
        assertThat(TwitchatEvents.ACTIONS.get("MATCH_ENDED")).isEmpty();
    }

    @Test
    void liveEventsOfferTheirDetailAfterTheCommonVariables() {
        assertThat(TwitchatEvents.VARIABLES.get("KILL_SCORED")).containsExactly("PROVIDER", "SUMMARY",
                "WEAPON", "HEADSHOT", "ROUND_KILL", "STREAK");
        assertThat(TwitchatEvents.VARIABLES.get("ROUND_WON")).containsExactly("PROVIDER", "SUMMARY",
                "SCORE", "REASON", "ROUND");
        assertThat(TwitchatEvents.VARIABLES.get("BOMB_PLANTED")).endsWith("BY_MEMBER", "BY", "SIDE");
        assertThat(TwitchatEvents.VARIABLES.get("TEAMMATE_ACE")).endsWith("TEAMMATE");
        assertThat(TwitchatEvents.VARIABLES.get("MATCH_STARTED")).endsWith("MAP", "MODE", "HERO");
        assertThat(TwitchatEvents.VARIABLES.get("KILLSTREAK_REACHED")).endsWith("STREAK", "LABEL");
        assertThat(TwitchatEvents.VARIABLES.get("TIP_RECEIVED")).endsWith("FROM", "AMOUNT");
        assertThat(TwitchatEvents.VARIABLES.get("BUILDING_LOST")).endsWith("BUILDING");
        // a type without detail of its own keeps the common variables
        assertThat(TwitchatEvents.VARIABLES.get("BUYBACK_USED")).containsExactly("PROVIDER", "SUMMARY");
    }

    @Test
    void eventsOfferTheirOwnVariablesOnly() {
        // the stream variables, CHANNEL and BASE_URL are in every event's scope, GAME_NAME included
        assertThat(TwitchatEvents.VARIABLES.get("CATEGORY_CHANGED_BY_CATAPULT")).containsExactly("PREVIOUS_GAME_NAME");
        assertThat(TwitchatEvents.VARIABLES.get("NOTIFICATION")).containsExactly("NOTIFICATION_TITLE",
                "NOTIFICATION_BODY", "NOTIFICATION_URL", "NOTIFICATION_LABEL");
        assertThat(TwitchatEvents.VARIABLES.get("RAIDED_BY_MEMBER")).containsExactly("RAIDER", "GAMES",
                "SESSION_DURATION");
        assertThat(TwitchatEvents.VARIABLES.get("STREAM_STARTED")).isEmpty();
    }
}
