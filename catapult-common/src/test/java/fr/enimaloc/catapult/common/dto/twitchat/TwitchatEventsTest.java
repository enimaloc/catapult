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
        assertThat(TwitchatEvents.VARIABLES.get("ACHIEVEMENT_UNLOCKED")).containsExactly("gameName", "provider",
                "achievementName", "achievementDescription", "rarity", "points");
        assertThat(TwitchatEvents.VARIABLES.get("STAT_CHANGED")).containsExactly("gameName", "provider", "statName",
                "oldValue", "newValue");
        assertThat(TwitchatEvents.VARIABLES.get("STAT_THRESHOLD_CROSSED")).containsExactly("gameName", "provider",
                "statName", "oldValue", "newValue", "threshold");
        assertThat(TwitchatEvents.ACTIONS.get("STAT_CHANGED")).isEmpty();
    }

    @Test
    void matchEndedOffersTheMatchVariables() {
        assertThat(TwitchatEvents.ALL).contains("MATCH_ENDED");
        assertThat(TwitchatEvents.VARIABLES.get("MATCH_ENDED")).containsExactly("gameName", "provider", "result",
                "summary", "champion", "kda", "lpDelta", "map", "score", "eloDelta", "pp", "accuracy", "rank",
                "opponent", "ratingDelta", "kills", "deaths", "assists", "mvps", "mode", "hero");
        assertThat(TwitchatEvents.ACTIONS.get("MATCH_ENDED")).isEmpty();
    }

    @Test
    void liveEventsOfferTheirDetailAfterTheCommonVariables() {
        assertThat(TwitchatEvents.VARIABLES.get("KILL_SCORED")).containsExactly("gameName", "provider", "summary",
                "weapon", "headshot", "roundKill", "streak");
        assertThat(TwitchatEvents.VARIABLES.get("ROUND_WON")).containsExactly("gameName", "provider", "summary",
                "score", "reason", "round");
        assertThat(TwitchatEvents.VARIABLES.get("BOMB_PLANTED")).endsWith("byMember", "by", "side");
        assertThat(TwitchatEvents.VARIABLES.get("TEAMMATE_ACE")).endsWith("teammate");
        assertThat(TwitchatEvents.VARIABLES.get("MATCH_STARTED")).endsWith("map", "mode", "hero");
        assertThat(TwitchatEvents.VARIABLES.get("KILLSTREAK_REACHED")).endsWith("streak", "label");
        assertThat(TwitchatEvents.VARIABLES.get("TIP_RECEIVED")).endsWith("from", "amount");
        assertThat(TwitchatEvents.VARIABLES.get("BUILDING_LOST")).endsWith("building");
        // a type without detail of its own keeps the common variables
        assertThat(TwitchatEvents.VARIABLES.get("BUYBACK_USED")).containsExactly("gameName", "provider", "summary");
        assertThat(TwitchatEvents.LIVE).containsAll(TwitchatEvents.LIVE_DETAIL_VARIABLES.keySet());
    }
}
