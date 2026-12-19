package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookFormat;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEvent;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import fr.enimaloc.catapult.service.template.StreamVariables;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class WebhookBodiesTest {

    private static final Instant AT = Instant.parse("2026-11-30T20:15:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    StreamVariables streamVariables = mock(StreamVariables.class);
    WebhookBodies bodies = new WebhookBodies(streamVariables);
    UserAccount user;
    UUID deliveryId = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @BeforeEach
    void setUp() {
        user = new UserAccount();
        user.setId(UUID.fromString("00000000-0000-0000-0000-0000000000aa"));
        user.setTwitchUsername("Streamer");
        when(streamVariables.forEvent(eq(user), any())).thenAnswer(invocation -> stream(invocation.getArgument(1)));
    }

    /** What StreamVariables gives: the event's game when it has one, else the stream's ("Stream game"). */
    private TemplateValues stream(String eventGame) {
        return TemplateValues.of(Map.of("GAME_NAME", eventGame == null ? "Stream game" : eventGame,
                "CATEGORY", "Cat", "TITLE", "Mon live", "ORIGINAL_TITLE", "Live", "DROP_NAME", "", "DROP_END", "",
                "GUEST_STARS", "", "@GUEST_STARS", "", "CHANNEL", user.getTwitchUsername(),
                "BASE_URL", "https://catapult.test"), Map.of("HAS_GAME", true, "IS_MATURE", false));
    }

    private Webhook webhook(WebhookFormat format, String content) {
        Webhook webhook = new Webhook();
        webhook.setUser(user);
        webhook.setFormat(format);
        webhook.setDiscordContent(content);
        return webhook;
    }

    private OutboundEvent categoryChange() {
        return new OutboundEvent(user, OutboundEventType.CATEGORY_CHANGED_BY_CATAPULT, AT,
                new OutboundData.CategoryChange(new OutboundData.GameRef("1", "Factorio", "77", "https://box/285x380.jpg"),
                        null));
    }

    private JsonNode render(Webhook webhook, OutboundEvent event, boolean test) {
        return JSON.readTree(bodies.render(webhook, event, deliveryId, test));
    }

    @Test
    void genericCategoryChange() {
        JsonNode body = render(webhook(WebhookFormat.GENERIC, null), categoryChange(), false);

        assertThat(body).isEqualTo(JSON.readTree("""
                {"id":"00000000-0000-0000-0000-000000000001","event":"category.changed_by_catapult",
                 "occurredAt":"2026-11-30T20:15:00Z","test":false,
                 "channel":{"id":"00000000-0000-0000-0000-0000000000aa","login":"streamer"},
                 "data":{"game":{"twitchId":"1","name":"Factorio","igdbId":"77","coverUrl":"https://box/285x380.jpg"},
                         "previousGame":null}}"""));
    }

    @Test
    void genericRaidStructured() {
        SessionRecap recap = new SessionRecap(List.of(
                new SessionRecap.Line("Factorio", "Factorio", Duration.ofMinutes(90)),
                new SessionRecap.Line("Just Chatting", null, Duration.ofMinutes(60))), Duration.ofMinutes(150));
        OutboundEvent raid = new OutboundEvent(user, OutboundEventType.RAIDED_BY_MEMBER, AT,
                new OutboundData.Raid("raider_a", "RaiderA", recap));

        JsonNode data = render(webhook(WebhookFormat.GENERIC, null), raid, true).get("data");

        assertThat(data).isEqualTo(JSON.readTree("""
                {"raider":{"login":"raider_a","displayName":"RaiderA"},
                 "session":{"durationSeconds":9000,"games":[
                   {"name":"Factorio","category":"Factorio","durationSeconds":5400},
                   {"name":null,"category":"Just Chatting","durationSeconds":3600}]}}"""));
    }

    @Test
    void genericNone_hasEmptyDataAndTestFlag() {
        JsonNode body = render(webhook(WebhookFormat.GENERIC, null),
                new OutboundEvent(user, OutboundEventType.STREAM_STARTED, AT, new OutboundData.None()), true);

        assertThat(body.get("data").isEmpty()).isTrue();
        assertThat(body.get("test").asBoolean()).isTrue();
    }

    @Test
    void discordEmbedAndContent() {
        JsonNode body = render(webhook(WebhookFormat.DISCORD, "On passe sur {{GAME_NAME}} !"), categoryChange(), false);

        assertThat(body.get("content").asString()).isEqualTo("On passe sur Factorio !");
        assertThat(body.get("allowed_mentions").get("parse").isEmpty()).isTrue();
        JsonNode embed = body.get("embeds").get(0);
        assertThat(embed.get("title").asString()).isEqualTo("Catégorie changée : Factorio");
        assertThat(embed.get("color").asInt()).isEqualTo(9520895);
        assertThat(embed.get("thumbnail").get("url").asString()).isEqualTo("https://box/285x380.jpg");
        assertThat(embed.get("url").asString()).isEqualTo("https://twitch.tv/streamer");
        assertThat(embed.get("timestamp").asString()).isEqualTo("2026-11-30T20:15:00Z");
    }

    @Test
    void discordWithoutContent_omitsIt_andTestIsMarked() {
        JsonNode body = render(webhook(WebhookFormat.DISCORD, null),
                new OutboundEvent(user, OutboundEventType.BOT_DISABLED, AT, new OutboundData.None()), true);

        assertThat(body.has("content")).isFalse();
        assertThat(body.get("embeds").get(0).get("title").asString()).isEqualTo("[test] Catapult désactivé");
    }

    @Test
    void discordContentTruncatedAt2000() {
        JsonNode body = render(webhook(WebhookFormat.DISCORD, "x".repeat(1995) + "{{GAME_NAME}}"), categoryChange(), false);

        assertThat(body.get("content").asString()).hasSize(2000);
    }

    private static final OutboundData.GameRef CS = new OutboundData.GameRef("32399", "Counter-Strike", null, null);
    private static final OutboundData.StatDelta ELO = new OutboundData.StatDelta("elo", "Elo", "1990", "2010",
            new BigDecimal("1990"), new BigDecimal("2010"));

    private OutboundEvent achievement() {
        return new OutboundEvent(user, OutboundEventType.ACHIEVEMENT_UNLOCKED, AT, new OutboundData.AchievementUnlocked(
                new OutboundData.GameRef("1", "Factorio", null, null), "steam",
                new OutboundData.AchievementInfo("ACH_ROCKET", "Lancement", "Lancer une fusée", "https://icon/a.jpg",
                        new BigDecimal("4.2"), null, AT)));
    }

    @Test
    void genericAchievementData() {
        JsonNode body = render(webhook(WebhookFormat.GENERIC, null), achievement(), false);

        assertThat(body.get("event").asString()).isEqualTo("achievement.unlocked");
        assertThat(body.get("data")).isEqualTo(JSON.readTree("""
                {"game":{"twitchId":"1","name":"Factorio","igdbId":null,"coverUrl":null},"provider":"steam",
                 "achievement":{"id":"ACH_ROCKET","name":"Lancement","description":"Lancer une fusée",
                   "iconUrl":"https://icon/a.jpg","rarity":4.2,"points":null,"unlockedAt":"2026-11-30T20:15:00Z"}}"""));
    }

    @Test
    void genericThresholdData() {
        OutboundEvent event = new OutboundEvent(user, OutboundEventType.STATS_THRESHOLD_CROSSED, AT,
                new OutboundData.ThresholdCrossed(CS, "faceit", ELO, new BigDecimal("2000"), "up"));

        JsonNode data = render(webhook(WebhookFormat.GENERIC, null), event, false).get("data");

        assertThat(data).isEqualTo(JSON.readTree("""
                {"game":{"twitchId":"32399","name":"Counter-Strike","igdbId":null,"coverUrl":null},"provider":"faceit",
                 "stat":{"key":"elo","name":"Elo","old":"1990","new":"2010","oldNumber":1990,"newNumber":2010},
                 "threshold":2000,"direction":"up"}"""));
    }

    @Test
    void discordAchievementEmbed() {
        JsonNode embed = render(webhook(WebhookFormat.DISCORD, "{{ACHIEVEMENT_NAME}} sur {{GAME_NAME}}"), achievement(),
                false).get("embeds").get(0);
        JsonNode body = render(webhook(WebhookFormat.DISCORD, "{{ACHIEVEMENT_NAME}} sur {{GAME_NAME}}"), achievement(),
                false);

        assertThat(embed.get("title").asString()).isEqualTo("Succès débloqué : Lancement");
        assertThat(embed.get("description").asString()).contains("Factorio").contains("Lancer une fusée");
        assertThat(embed.get("thumbnail").get("url").asString()).isEqualTo("https://icon/a.jpg");
        assertThat(embed.get("color").asInt()).isEqualTo(0xF1C40F);
        assertThat(body.get("content").asString()).isEqualTo("Lancement sur Factorio");
    }

    @Test
    void discordStatChanged() {
        OutboundEvent event = new OutboundEvent(user, OutboundEventType.STATS_CHANGED, AT,
                new OutboundData.StatChanged(CS, "faceit", ELO));

        JsonNode embed = render(webhook(WebhookFormat.DISCORD, null), event, false).get("embeds").get(0);

        assertThat(embed.get("title").asString()).isEqualTo("Stat modifiée : Elo");
        assertThat(embed.get("description").asString()).contains("1990 → 2010").contains("Counter-Strike");
        assertThat(embed.get("color").asInt()).isEqualTo(0x3498DB);
    }

    @Test
    void discordThreshold() {
        OutboundEvent event = new OutboundEvent(user, OutboundEventType.STATS_THRESHOLD_CROSSED, AT,
                new OutboundData.ThresholdCrossed(CS, "faceit", ELO, new BigDecimal("2000"), "up"));

        JsonNode embed = render(webhook(WebhookFormat.DISCORD, null), event, false).get("embeds").get(0);

        assertThat(embed.get("title").asString()).isEqualTo("Palier franchi : Elo");
        assertThat(embed.get("description").asString()).contains("2000").contains("2010");
        assertThat(embed.get("color").asInt()).isEqualTo(0x2ECC71);
    }

    private OutboundEvent matchEnded(String result) {
        return new OutboundEvent(user, OutboundEventType.MATCH_ENDED, AT,
                new OutboundData.MatchEnded(CS, "riot", "EUW1_1", result, Instant.parse("2026-11-30T20:10:00Z"), 1800,
                        "Victoire en 30 min", java.util.Map.of("champion", "Ahri", "kda", "8/2/11", "lpDelta", 21)));
    }

    @Test
    void discordMatchEndedIsGreenOnAWinWithTheSummaryAsDescription() {
        OutboundEvent event = matchEnded("win");

        JsonNode embed = render(webhook(WebhookFormat.DISCORD, null), event, false).get("embeds").get(0);

        assertThat(embed.get("title").asString()).isEqualTo("Fin de partie");
        assertThat(embed.get("description").asString()).contains("Victoire en 30 min").contains("Counter-Strike");
        assertThat(embed.get("color").asInt()).isEqualTo(0x2ECC71);
        assertThat(embed.get("fields").toString()).contains("Ahri").contains("8/2/11").contains("21");
    }

    @Test
    void discordMatchEndedIsRedOnALossAndGreyOtherwise() {
        assertThat(render(webhook(WebhookFormat.DISCORD, null), matchEnded("loss"), false)
                .get("embeds").get(0).get("color").asInt()).isEqualTo(0xE74C3C);
        assertThat(render(webhook(WebhookFormat.DISCORD, null), matchEnded("draw"), false)
                .get("embeds").get(0).get("color").asInt()).isEqualTo(0x95A5A6);
    }

    @Test
    void genericMatchEndedCarriesTheDetail() {
        JsonNode data = render(webhook(WebhookFormat.GENERIC, null), matchEnded("win"), false).get("data");

        assertThat(data).isEqualTo(JSON.readTree("""
                {"game":{"twitchId":"32399","name":"Counter-Strike","igdbId":null,"coverUrl":null},"provider":"riot",
                 "matchId":"EUW1_1","result":"win","endedAt":"2026-11-30T20:10:00Z","durationSeconds":1800,
                 "summary":"Victoire en 30 min","detail":{"champion":"Ahri","kda":"8/2/11","lpDelta":21}}"""));
    }

    @Test
    void discordMatchEndedSkipsBlankDetailValuesAndTruncatesTheOthers() {
        java.util.Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("champion", "Ahri");
        detail.put("kda", "  ");
        detail.put("map", "");
        detail.put("rank", null);
        detail.put("x".repeat(300), "y".repeat(2000));
        OutboundEvent event = new OutboundEvent(user, OutboundEventType.MATCH_ENDED, AT,
                new OutboundData.MatchEnded(CS, "riot", "m1", "win", AT, null, "Victoire", detail));

        JsonNode fields = render(webhook(WebhookFormat.DISCORD, null), event, false).get("embeds").get(0).get("fields");

        assertThat(fields).hasSize(2);
        assertThat(fields.get(0).get("name").asString()).isEqualTo("Champion");
        assertThat(fields.get(1).get("name").asString()).hasSize(256);
        assertThat(fields.get(1).get("value").asString()).hasSize(1024);
    }

    @Test
    void discordMatchEndedWithoutSummaryHasNoLeadingNewline() {
        OutboundEvent event = new OutboundEvent(user, OutboundEventType.MATCH_ENDED, AT,
                new OutboundData.MatchEnded(CS, "riot", "m1", "win", AT, null, null, java.util.Map.of()));

        JsonNode embed = render(webhook(WebhookFormat.DISCORD, null), event, false).get("embeds").get(0);

        assertThat(embed.get("description").asString()).isEqualTo("Sur Counter-Strike");
        assertThat(embed.has("fields")).isFalse();
    }

    @Test
    void discordDetailFields_areNamedInFrench_andYesNo() {
        java.util.Map<String, Object> detail = new java.util.LinkedHashMap<>();
        detail.put("weapon", "AK-47");
        detail.put("headshot", false);
        detail.put("roundKill", 2);
        detail.put("opponentRating", 1500);
        OutboundEvent event = new OutboundEvent(user, OutboundEventType.KILL_SCORED, AT,
                new OutboundData.LiveGameEvent(CS, "gsi", "Kill", detail));

        JsonNode fields = render(webhook(WebhookFormat.DISCORD, null), event, false).get("embeds").get(0).get("fields");

        assertThat(fields).extracting(field -> field.get("name").asString())
                .containsExactly("Arme", "Headshot", "Kill de la manche", "Opponent rating");
        assertThat(fields.get(1).get("value").asString()).isEqualTo("Non");
        assertThat(fields.get(2).get("value").asString()).isEqualTo("2");
    }

    private OutboundEvent live(OutboundEventType type, String summary) {
        return new OutboundEvent(user, type, AT, new OutboundData.LiveGameEvent(CS, "gsi", summary,
                java.util.Map.of("weapon", "AK-47", "headshot", true)));
    }

    @Test
    void liveEventDiscordEmbed() {
        JsonNode embed = render(webhook(WebhookFormat.DISCORD, null),
                live(OutboundEventType.KILL_SCORED, "Kill à l'AK-47 (headshot)"), false).get("embeds").get(0);

        assertThat(embed.get("title").asString()).isEqualTo("Kill");
        assertThat(embed.get("color").asInt()).isEqualTo(0x2ECC71);
        assertThat(embed.get("description").asString()).contains("Kill à l'AK-47 (headshot)").contains("Counter-Strike");
        assertThat(embed.get("fields").toString()).contains("AK-47");

        JsonNode died = render(webhook(WebhookFormat.DISCORD, null), live(OutboundEventType.PLAYER_DIED, "Mort"), false)
                .get("embeds").get(0);
        assertThat(died.get("color").asInt()).isEqualTo(0xE74C3C);
        JsonNode planted = render(webhook(WebhookFormat.DISCORD, null), live(OutboundEventType.BOMB_PLANTED, "Bombe"),
                false).get("embeds").get(0);
        assertThat(planted.get("color").asInt()).isEqualTo(0x95A5A6);
        assertThat(render(webhook(WebhookFormat.DISCORD, null), live(OutboundEventType.ROUND_WON, "x"), false)
                .get("embeds").get(0).get("title").asString()).isEqualTo("Manche gagnée");
    }

    @Test
    void everyLiveTypeHasAFrenchTitleAndAColour() {
        for (OutboundEventType type : OutboundEventType.values()) {
            if (type.live()) {
                JsonNode embed = render(webhook(WebhookFormat.DISCORD, null), live(type, "x"), false)
                        .get("embeds").get(0);
                assertThat(embed.get("title").asString()).isNotBlank();
                assertThat(embed.get("color").asInt()).isIn(0x2ECC71, 0xE74C3C, 0x95A5A6);
            }
        }
    }

    @Test
    void genericLiveEventCarriesTypeSummaryAndDetail() {
        JsonNode data = render(webhook(WebhookFormat.GENERIC, null),
                live(OutboundEventType.KILL_SCORED, "Kill à l'AK-47 (headshot)"), false).get("data");

        assertThat(data.get("type").asString()).isEqualTo("kill.scored");
        assertThat(data.get("provider").asString()).isEqualTo("gsi");
        assertThat(data.get("summary").asString()).isEqualTo("Kill à l'AK-47 (headshot)");
        assertThat(data.get("detail")).isEqualTo(JSON.readTree("{\"weapon\":\"AK-47\",\"headshot\":true}"));
        assertThat(data.get("game").get("name").asString()).isEqualTo("Counter-Strike");
    }

    @Test
    void discordContentCanUseLiveVariables() {
        JsonNode body = render(webhook(WebhookFormat.DISCORD, "{{SUMMARY}} ({{WEAPON}}) sur {{GAME_NAME}}"),
                live(OutboundEventType.KILL_SCORED, "Kill"), false);

        assertThat(body.get("content").asString()).isEqualTo("Kill (AK-47) sur Counter-Strike");
    }

    @Test
    void discordContent_rendersConditionsAndStreamVariables() {
        Webhook webhook = webhook(WebhookFormat.DISCORD,
                "{{ GAME }} / {{TITLE}} {{HAS_GAME ? [[sur {{GAME_NAME}}]] : [[rien]]}} "
                        + "{{IS_MATURE ? [[18+]] : [[tout public]]}}");
        webhook.setEvents("*");

        JsonNode body = render(webhook, categoryChange(), false);

        assertThat(body.get("content").asString()).isEqualTo("Factorio / Mon live sur Factorio tout public");
    }

    @Test
    void discordContent_unionScope_andEmptyElsewhere() {
        Webhook webhook = webhook(WebhookFormat.DISCORD, "[{{ACHIEVEMENT_NAME}}] {{PREVIOUS_GAME_NAME}}|{{fooBar}}");
        webhook.setEvents("*");

        JsonNode started = render(webhook,
                new OutboundEvent(user, OutboundEventType.STREAM_STARTED, AT, new OutboundData.None()), false);
        JsonNode unlocked = render(webhook, achievement(), false);

        assertThat(started.get("content").asString()).isEqualTo("[] |{{fooBar}}");
        assertThat(unlocked.get("content").asString()).isEqualTo("[Lancement] |{{fooBar}}");
    }

    @Test
    void discordContent_usesTheRaidAndGameEventsUpperSnakeNames() {
        OutboundEvent raid = new OutboundEvent(user, OutboundEventType.RAIDED_BY_MEMBER, AT, new OutboundData.Raid(
                "raider_a", "RaiderA", new SessionRecap(List.of(new SessionRecap.Line("Factorio", "Factorio",
                Duration.ofMinutes(90))), Duration.ofMinutes(90))));

        assertThat(render(webhook(WebhookFormat.DISCORD, "{{RAIDER}} {{SESSION_DURATION}}"), raid, false)
                .get("content").asString()).startsWith("RaiderA ");
        assertThat(render(webhook(WebhookFormat.DISCORD, "{{LP_DELTA}} {{CHAMPION}}"), matchEnded("win"), false)
                .get("content").asString()).isEqualTo("21 Ahri");
    }

    @Test
    void channel_isLoginAsIs() {
        JsonNode body = render(webhook(WebhookFormat.DISCORD, "{{CHANNEL}}"), categoryChange(), false);

        assertThat(body.get("content").asString()).isEqualTo("Streamer");
        assertThat(body.get("embeds").get(0).get("url").asString()).isEqualTo("https://twitch.tv/streamer");
    }
}
