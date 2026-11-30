package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookFormat;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEvent;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookBodiesTest {

    private static final Instant AT = Instant.parse("2026-11-30T20:15:00Z");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    WebhookBodies bodies = new WebhookBodies();
    UserAccount user;
    UUID deliveryId = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @BeforeEach
    void setUp() {
        user = new UserAccount();
        user.setId(UUID.fromString("00000000-0000-0000-0000-0000000000aa"));
        user.setTwitchUsername("Streamer");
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
        JsonNode body = render(webhook(WebhookFormat.DISCORD, "On passe sur {{gameName}} !"), categoryChange(), false);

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
        JsonNode body = render(webhook(WebhookFormat.DISCORD, "x".repeat(1995) + "{{gameName}}"), categoryChange(), false);

        assertThat(body.get("content").asString()).hasSize(2000);
    }
}
