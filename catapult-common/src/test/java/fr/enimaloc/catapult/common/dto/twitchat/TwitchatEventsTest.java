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
}
