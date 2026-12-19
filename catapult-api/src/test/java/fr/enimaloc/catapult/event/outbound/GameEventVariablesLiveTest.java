package fr.enimaloc.catapult.event.outbound;

import fr.enimaloc.catapult.common.template.TemplateCatalog;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class GameEventVariablesLiveTest {

    private static final OutboundData.GameRef CS2 = new OutboundData.GameRef("32399", "Counter-Strike", null, null);

    @Test
    void aLiveEventExposesItsSummaryGameAndEveryDetailEntry() {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("weapon", "AK-47");
        detail.put("headshot", true);
        detail.put("roundKills", 2);
        detail.put("missing", null);

        Map<String, String> variables = GameEventVariables.of(
                new OutboundData.LiveGameEvent(CS2, "gsi", "Kill à l'AK-47 (headshot)", detail));

        assertThat(variables).containsEntry("SUMMARY", "Kill à l'AK-47 (headshot)")
                .containsEntry("GAME_NAME", "Counter-Strike").containsEntry("PROVIDER", "gsi")
                .containsEntry("WEAPON", "AK-47").containsEntry("HEADSHOT", "true").containsEntry("ROUND_KILLS", "2")
                .containsEntry("MISSING", "");
    }

    @Test
    void aDetailEntryNeverReplacesTheSummaryOrTheGame() {
        Map<String, String> variables = GameEventVariables.of(new OutboundData.LiveGameEvent(CS2, "gsi", "Kill",
                Map.of("summary", "x", "gameName", "y")));

        assertThat(variables).containsEntry("SUMMARY", "Kill").containsEntry("GAME_NAME", "Counter-Strike");
    }

    @Test
    void noGameNoDetail_isEmptyNotNull() {
        Map<String, String> variables = GameEventVariables.of(new OutboundData.LiveGameEvent(null, "gsi", null, null));

        assertThat(variables).containsEntry("SUMMARY", "").containsEntry("GAME_NAME", "");
    }

    @Test
    void namesAreUpperSnake_andKnownToTheirEventsScope() {
        Map<String, String> match = GameEventVariables.of(new OutboundData.MatchEnded(CS2, "riot", "m1", "win",
                Instant.EPOCH, 1800, "Victoire", Map.of("lpDelta", 21, "kda", "8/2/11")));
        Map<String, String> achievement = GameEventVariables.of(new OutboundData.AchievementUnlocked(CS2, "steam",
                new OutboundData.AchievementInfo("a", "Lancement", "Lancer", null, null, 10, Instant.EPOCH)));
        Map<String, String> threshold = GameEventVariables.of(new OutboundData.ThresholdCrossed(CS2, "steam",
                new OutboundData.StatDelta("elo", "Elo", "1990", "2010", null, null), new BigDecimal("2000"), "up"));

        assertThat(match).containsEntry("LP_DELTA", "21").containsEntry("KDA", "8/2/11").containsEntry("RESULT", "win")
                .containsEntry("ELO_DELTA", "");
        assertThat(achievement).containsEntry("ACHIEVEMENT_NAME", "Lancement").containsEntry("POINTS", "10");
        assertThat(threshold).containsEntry("STAT_NAME", "Elo").containsEntry("THRESHOLD", "2000");
        assertThat(match.keySet()).allMatch(TemplateCatalog.event("match.ended")::hasVariable);
        assertThat(achievement.keySet()).allMatch(TemplateCatalog.event("achievement.unlocked")::hasVariable);
        assertThat(threshold.keySet()).allMatch(TemplateCatalog.event("stats.threshold_crossed")::hasVariable);
    }
}
