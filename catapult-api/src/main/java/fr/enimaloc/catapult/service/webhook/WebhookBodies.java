package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookFormat;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEvent;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * The body a webhook receives for an event: Catapult's generic envelope (a public contract: fields are only ever
 * added) or a Discord message with an embed. The Discord texts are French: Discord messages do not go through the
 * web's translations.
 */
@Component
public class WebhookBodies {

    static final int DISCORD_CONTENT_MAX = 2000;
    private static final String TEST_MARK = "[test] ";

    private final JsonMapper json = JsonMapper.builder().build();

    public String render(Webhook webhook, OutboundEvent event, UUID deliveryId, boolean test) {
        ObjectNode body = webhook.getFormat() == WebhookFormat.DISCORD
                ? discord(webhook, event, test)
                : generic(event, deliveryId, test);
        return json.writeValueAsString(body);
    }

    private ObjectNode generic(OutboundEvent event, UUID deliveryId, boolean test) {
        ObjectNode body = json.createObjectNode();
        body.put("id", deliveryId.toString());
        body.put("event", event.type().wireName());
        body.put("occurredAt", event.occurredAt().toString());
        body.put("test", test);
        ObjectNode channel = body.putObject("channel");
        channel.put("id", event.user().getId().toString());
        channel.put("login", login(event));
        body.set("data", data(event.data()));
        return body;
    }

    private ObjectNode data(OutboundData data) {
        ObjectNode node = json.createObjectNode();
        switch (data) {
            case OutboundData.CategoryChange change -> {
                node.set("game", game(change.game()));
                node.set("previousGame", game(change.previous()));
            }
            case OutboundData.Raid raid -> {
                ObjectNode raider = node.putObject("raider");
                raider.put("login", raid.raiderLogin());
                raider.put("displayName", raid.raiderDisplayName());
                ObjectNode session = node.putObject("session");
                session.put("durationSeconds", raid.recap().total().toSeconds());
                ArrayNode games = session.putArray("games");
                for (SessionRecap.Line line : raid.recap().lines()) {
                    ObjectNode game = games.addObject();
                    game.put("name", line.gameName());
                    game.put("category", line.categoryName());
                    game.put("durationSeconds", line.duration().toSeconds());
                }
            }
            case OutboundData.None none -> {
                // no data
            }
        }
        return node;
    }

    private ObjectNode game(OutboundData.GameRef game) {
        if (game == null) {
            return null;
        }
        ObjectNode node = json.createObjectNode();
        node.put("twitchId", game.twitchId());
        node.put("name", game.name());
        node.put("igdbId", game.igdbId());
        node.put("coverUrl", game.coverUrl());
        return node;
    }

    private ObjectNode discord(Webhook webhook, OutboundEvent event, boolean test) {
        ObjectNode body = json.createObjectNode();
        if (webhook.getDiscordContent() != null && !webhook.getDiscordContent().isBlank()) {
            String content = render(webhook.getDiscordContent(), variables(event));
            body.put("content", content.length() > DISCORD_CONTENT_MAX ? content.substring(0, DISCORD_CONTENT_MAX) : content);
        }
        ObjectNode embed = body.putArray("embeds").addObject();
        embed.put("title", (test ? TEST_MARK : "") + title(event));
        String description = description(event);
        if (description != null) {
            embed.put("description", description);
        }
        embed.put("color", color(event.type()));
        String cover = event.data() instanceof OutboundData.CategoryChange change ? change.game().coverUrl() : null;
        if (cover != null) {
            embed.putObject("thumbnail").put("url", cover);
        }
        embed.put("url", "https://twitch.tv/" + login(event));
        embed.put("timestamp", event.occurredAt().toString());
        body.putObject("allowed_mentions").putArray("parse");
        return body;
    }

    private static String title(OutboundEvent event) {
        return switch (event.type()) {
            case CATEGORY_CHANGED_BY_CATAPULT -> "Catégorie changée : " + gameName(event);
            case CATEGORY_CHANGED_MANUALLY -> "Catégorie changée à la main : " + gameName(event);
            case STREAM_STARTED -> "Le stream commence";
            case BOT_ENABLED -> "Catapult activé";
            case BOT_DISABLED -> "Catapult désactivé";
            case NO_GAME_DETECTED -> "Aucun jeu détecté";
            case RAIDED_BY_MEMBER -> "Raid de " + ((OutboundData.Raid) event.data()).raiderDisplayName();
        };
    }

    private static String description(OutboundEvent event) {
        return switch (event.data()) {
            case OutboundData.CategoryChange change when change.previous() != null && change.previous().name() != null ->
                    "Avant : " + change.previous().name();
            case OutboundData.Raid raid -> raid.recap().gamesText() + "\n\nDurée : " + SessionRecap.format(raid.recap().total());
            default -> null;
        };
    }

    private static int color(OutboundEventType type) {
        return switch (type) {
            case CATEGORY_CHANGED_BY_CATAPULT, CATEGORY_CHANGED_MANUALLY -> 0x9146FF;
            case STREAM_STARTED -> 0x2ECC71;
            case BOT_ENABLED, BOT_DISABLED -> 0x95A5A6;
            case NO_GAME_DETECTED -> 0xE67E22;
            case RAIDED_BY_MEMBER -> 0xE91E63;
        };
    }

    /** The variables a Discord message may use: the same names as the event's Twitchat variables. */
    static Map<String, String> variables(OutboundEvent event) {
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("channel", login(event));
        variables.put("gameName", "");
        variables.put("previousGameName", "");
        variables.put("raider", "");
        variables.put("games", "");
        variables.put("sessionDuration", "");
        switch (event.data()) {
            case OutboundData.CategoryChange change -> {
                variables.put("gameName", nullToEmpty(change.game().name()));
                variables.put("previousGameName", change.previous() == null ? "" : nullToEmpty(change.previous().name()));
            }
            case OutboundData.Raid raid -> {
                variables.put("raider", nullToEmpty(raid.raiderDisplayName()));
                variables.put("games", raid.recap().gamesText());
                variables.put("sessionDuration", SessionRecap.format(raid.recap().total()));
            }
            case OutboundData.None none -> {
                // only the channel
            }
        }
        return variables;
    }

    private static String render(String template, Map<String, String> variables) {
        String out = template;
        for (Map.Entry<String, String> variable : variables.entrySet()) {
            out = out.replace("{{" + variable.getKey() + "}}", variable.getValue());
        }
        return out;
    }

    private static String gameName(OutboundEvent event) {
        return nullToEmpty(((OutboundData.CategoryChange) event.data()).game().name());
    }

    private static String login(OutboundEvent event) {
        String login = event.user().getTwitchUsername();
        return login == null ? "" : login.toLowerCase(Locale.ROOT);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
