package fr.enimaloc.catapult.service.webhook;

import fr.enimaloc.catapult.common.template.Template;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.domain.webhook.Webhook;
import fr.enimaloc.catapult.domain.webhook.WebhookFormat;
import fr.enimaloc.catapult.event.outbound.GameEventVariables;
import fr.enimaloc.catapult.event.outbound.OutboundData;
import fr.enimaloc.catapult.event.outbound.OutboundEvent;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import fr.enimaloc.catapult.service.template.EventMessageValues;
import fr.enimaloc.catapult.service.template.StreamVariables;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The body a webhook receives for an event: Catapult's generic envelope (a public contract: fields are only ever
 * added) or a Discord message with an embed. The Discord texts are French: Discord messages do not go through the
 * web's translations.
 */
@Component
public class WebhookBodies {

    static final int DISCORD_CONTENT_MAX = 2000;
    /** Discord refuses an embed with more fields than this. */
    private static final int DISCORD_FIELDS_MAX = 25;
    private static final int DISCORD_FIELD_NAME_MAX = 256;
    private static final int DISCORD_FIELD_VALUE_MAX = 1024;
    private static final String TEST_MARK = "[test] ";
    /** The French names of the detail fields the live events and the matches fill (see GameEventVariables). */
    private static final Map<String, String> DETAIL_FIELD_NAMES = Map.ofEntries(
            Map.entry("weapon", "Arme"), Map.entry("headshot", "Headshot"),
            Map.entry("roundKill", "Kill de la manche"), Map.entry("streak", "Série"), Map.entry("kills", "Kills"),
            Map.entry("deaths", "Morts"), Map.entry("assists", "Assists"), Map.entry("round", "Manche"),
            Map.entry("score", "Score"), Map.entry("side", "Camp"), Map.entry("team", "Équipe"),
            Map.entry("teammate", "Coéquipier"), Map.entry("against", "Contre"), Map.entry("by", "Par"),
            Map.entry("byMember", "Par un membre"), Map.entry("hero", "Héros"), Map.entry("item", "Objet"),
            Map.entry("level", "Niveau"), Map.entry("building", "Bâtiment"), Map.entry("reason", "Raison"),
            Map.entry("snatched", "Volée"), Map.entry("ultimate", "Ultime"), Map.entry("label", "Libellé"),
            Map.entry("champion", "Champion"), Map.entry("kda", "KDA"), Map.entry("lpDelta", "LP"),
            Map.entry("eloDelta", "Elo"), Map.entry("ratingDelta", "Cote"), Map.entry("rank", "Rang"),
            Map.entry("map", "Carte"), Map.entry("mode", "Mode"), Map.entry("placement", "Place"),
            Map.entry("opponent", "Adversaire"), Map.entry("accuracy", "Précision"), Map.entry("pp", "pp"),
            Map.entry("mvps", "MVP"), Map.entry("passed", "Réussi"));

    private final JsonMapper json = JsonMapper.builder().build();
    private final StreamVariables streamVariables;

    public WebhookBodies(StreamVariables streamVariables) {
        this.streamVariables = streamVariables;
    }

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
        ObjectNode data = data(event.data());
        if (event.data() instanceof OutboundData.LiveGameEvent) {
            data.put("type", event.type().wireName());
        }
        body.set("data", data);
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
            case OutboundData.AchievementUnlocked unlocked -> {
                node.set("game", game(unlocked.game()));
                node.put("provider", unlocked.provider());
                OutboundData.AchievementInfo info = unlocked.achievement();
                ObjectNode achievement = node.putObject("achievement");
                achievement.put("id", info.id());
                achievement.put("name", info.name());
                achievement.put("description", info.description());
                achievement.put("iconUrl", info.iconUrl());
                achievement.put("rarity", info.rarity());
                achievement.put("points", info.points());
                achievement.put("unlockedAt", info.unlockedAt() == null ? null : info.unlockedAt().toString());
            }
            case OutboundData.StatChanged changed -> {
                node.set("game", game(changed.game()));
                node.put("provider", changed.provider());
                node.set("stat", stat(changed.stat()));
            }
            case OutboundData.ThresholdCrossed crossed -> {
                node.set("game", game(crossed.game()));
                node.put("provider", crossed.provider());
                node.set("stat", stat(crossed.stat()));
                node.put("threshold", crossed.threshold());
                node.put("direction", crossed.direction());
            }
            case OutboundData.MatchEnded ended -> {
                node.set("game", game(ended.game()));
                node.put("provider", ended.provider());
                node.put("matchId", ended.matchId());
                node.put("result", ended.result());
                node.put("endedAt", ended.endedAt() == null ? null : ended.endedAt().toString());
                node.put("durationSeconds", ended.durationSeconds());
                node.put("summary", ended.summary());
                node.set("detail", json.valueToTree(ended.detail() == null ? Map.of() : ended.detail()));
            }
            case OutboundData.LiveGameEvent live -> {
                node.set("game", game(live.game()));
                node.put("provider", live.provider());
                node.put("summary", live.summary());
                node.set("detail", json.valueToTree(live.detail() == null ? Map.of() : live.detail()));
            }
            case OutboundData.None none -> {
                // no data
            }
        }
        return node;
    }

    private ObjectNode stat(OutboundData.StatDelta delta) {
        ObjectNode stat = json.createObjectNode();
        stat.put("key", delta.key());
        stat.put("name", delta.name());
        stat.put("old", delta.oldValue());
        stat.put("new", delta.newValue());
        stat.put("oldNumber", delta.oldNumber());
        stat.put("newNumber", delta.newNumber());
        return stat;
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
            String content = Template.parse(webhook.getDiscordContent(), true).render(values(webhook, event));
            body.put("content", truncate(content, DISCORD_CONTENT_MAX));
        }
        ObjectNode embed = body.putArray("embeds").addObject();
        embed.put("title", (test ? TEST_MARK : "") + title(event));
        String description = description(event);
        if (description != null) {
            embed.put("description", description);
        }
        embed.put("color", color(event));
        Map<String, Object> detail = switch (event.data()) {
            case OutboundData.MatchEnded ended -> ended.detail();
            case OutboundData.LiveGameEvent live -> live.detail();
            default -> null;
        };
        if (detail != null) {
            ArrayNode fields = embed.putArray("fields");
            detail.forEach((key, value) -> {
                // Discord rejects the whole embed on an empty value or an oversized name or value
                if (value != null && !value.toString().isBlank() && fields.size() < DISCORD_FIELDS_MAX) {
                    ObjectNode field = fields.addObject();
                    field.put("name", truncate(fieldName(key), DISCORD_FIELD_NAME_MAX));
                    field.put("value", truncate(fieldValue(value), DISCORD_FIELD_VALUE_MAX));
                    field.put("inline", true);
                }
            });
            if (fields.isEmpty()) {
                embed.remove("fields");
            }
        }
        String cover = switch (event.data()) {
            case OutboundData.CategoryChange change -> change.game().coverUrl();
            case OutboundData.AchievementUnlocked unlocked -> unlocked.achievement().iconUrl();
            default -> null;
        };
        if (cover != null) {
            embed.putObject("thumbnail").put("url", cover);
        }
        embed.put("url", "https://twitch.tv/" + login(event));
        embed.put("timestamp", event.occurredAt().toString());
        body.putObject("allowed_mentions").putArray("parse");
        return body;
    }

    /**
     * A detail field's name as an embed shows it, in French like the rest of the embed: the known keys of the live
     * events and the matches, else the camelCase key spelled out ({@code opponentRating} → {@code Opponent rating}).
     */
    static String fieldName(String key) {
        String known = DETAIL_FIELD_NAMES.get(key);
        if (known != null) {
            return known;
        }
        String spelled = key.replaceAll("([a-z0-9])([A-Z])", "$1 $2").toLowerCase(Locale.ROOT);
        return spelled.isEmpty() ? key : Character.toUpperCase(spelled.charAt(0)) + spelled.substring(1);
    }

    private static String fieldValue(Object value) {
        if (value instanceof Boolean yes) {
            return yes ? "Oui" : "Non";
        }
        return value.toString();
    }

    private static String truncate(String text, int max) {
        return text.length() > max ? text.substring(0, max) : text;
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
            case ACHIEVEMENT_UNLOCKED -> "Succès débloqué : "
                    + nullToEmpty(((OutboundData.AchievementUnlocked) event.data()).achievement().name());
            case STATS_CHANGED -> "Stat modifiée : " + nullToEmpty(((OutboundData.StatChanged) event.data()).stat().name());
            case STATS_THRESHOLD_CROSSED -> "Palier franchi : "
                    + nullToEmpty(((OutboundData.ThresholdCrossed) event.data()).stat().name());
            case MATCH_ENDED -> "Fin de partie";
            case KILL_SCORED -> "Kill";
            case PLAYER_DIED -> "Mort";
            case ASSIST_MADE -> "Assist";
            case MULTIKILL_SCORED -> "Multi-kill";
            case KILLSTREAK_REACHED -> "Série de kills";
            case ROUND_WON -> "Manche gagnée";
            case ROUND_LOST -> "Manche perdue";
            case MVP_EARNED -> "MVP";
            case BOMB_PLANTED -> "Bombe posée";
            case BOMB_DEFUSED -> "Bombe désamorcée";
            case BOMB_EXPLODED -> "Bombe explosée";
            case CLUTCH_WON -> "Clutch";
            case OPENING_KILL -> "Premier kill de la manche";
            case TEAMMATE_ACE -> "Ace d'un coéquipier";
            case MATCH_STARTED -> "Début de partie";
            case HERO_LEVEL_UP -> "Niveau supérieur";
            case ITEM_PURCHASED -> "Objet acheté";
            case ROSHAN_KILLED -> "Roshan";
            case AEGIS_PICKED_UP -> "Égide récupérée";
            case TIP_RECEIVED -> "Tip reçu";
            case BUILDING_LOST -> "Bâtiment perdu";
            case BUYBACK_USED -> "Buyback";
        };
    }

    private static String description(OutboundEvent event) {
        return switch (event.data()) {
            case OutboundData.CategoryChange change when change.previous() != null && change.previous().name() != null ->
                    "Avant : " + change.previous().name();
            case OutboundData.Raid raid -> raid.recap().gamesText() + "\n\nDurée : " + SessionRecap.format(raid.recap().total());
            case OutboundData.AchievementUnlocked unlocked -> {
                OutboundData.AchievementInfo info = unlocked.achievement();
                StringBuilder text = new StringBuilder("Sur ").append(name(unlocked.game()));
                if (info.description() != null && !info.description().isBlank()) {
                    text.append("\n").append(info.description());
                }
                if (info.rarity() != null) {
                    text.append("\nRareté : ").append(info.rarityText());
                }
                yield text.toString();
            }
            case OutboundData.StatChanged changed -> changed.stat().oldValue() + " → " + changed.stat().newValue()
                    + "\nSur " + name(changed.game());
            case OutboundData.ThresholdCrossed crossed -> (crossed.direction().equals("up") ? "Au-dessus de " : "Sous ")
                    + crossed.threshold().toPlainString() + " : " + crossed.stat().newValue()
                    + "\nSur " + name(crossed.game());
            case OutboundData.MatchEnded ended -> (ended.summary() == null || ended.summary().isBlank() ? "" : ended.summary() + "\n")
                    + "Sur " + name(ended.game());
            case OutboundData.LiveGameEvent live -> (live.summary() == null || live.summary().isBlank() ? "" : live.summary() + "\n")
                    + "Sur " + name(live.game());
            default -> null;
        };
    }

    private static int color(OutboundEvent event) {
        if (event.data() instanceof OutboundData.MatchEnded ended) {
            return "win".equals(ended.result()) ? 0x2ECC71 : "loss".equals(ended.result()) ? 0xE74C3C : 0x95A5A6;
        }
        return switch (event.type()) {
            case CATEGORY_CHANGED_BY_CATAPULT, CATEGORY_CHANGED_MANUALLY -> 0x9146FF;
            case STREAM_STARTED -> 0x2ECC71;
            case BOT_ENABLED, BOT_DISABLED -> 0x95A5A6;
            case NO_GAME_DETECTED -> 0xE67E22;
            case RAIDED_BY_MEMBER -> 0xE91E63;
            case ACHIEVEMENT_UNLOCKED -> 0xF1C40F;
            case STATS_CHANGED -> 0x3498DB;
            case STATS_THRESHOLD_CROSSED -> 0x2ECC71;
            case MATCH_ENDED -> 0x95A5A6;
            case KILL_SCORED, ROUND_WON, MVP_EARNED, CLUTCH_WON, TEAMMATE_ACE, MULTIKILL_SCORED, KILLSTREAK_REACHED,
                 OPENING_KILL, AEGIS_PICKED_UP, TIP_RECEIVED, HERO_LEVEL_UP, ITEM_PURCHASED -> 0x2ECC71;
            case PLAYER_DIED, ROUND_LOST, BUILDING_LOST -> 0xE74C3C;
            case ASSIST_MADE, BOMB_PLANTED, BOMB_DEFUSED, BOMB_EXPLODED, MATCH_STARTED, ROSHAN_KILLED, BUYBACK_USED ->
                    0x95A5A6;
        };
    }

    /**
     * What a Discord message is rendered with: the stream's values, then the event's own. A variable of any event the
     * webhook subscribes to (or of this one) that the event doesn't carry is empty; any other name stays as typed.
     */
    private TemplateValues values(Webhook webhook, OutboundEvent event) {
        Map<String, String> own = eventVariables(event);
        return new EventMessageValues(streamVariables.forEvent(event.user(), EventMessageValues.game(own)), own,
                scope(webhook.getEvents(), event.type().wireName()));
    }

    private static final int SCOPE_CACHE_MAX = 256;
    private static final Map<String, TemplateScope> SCOPES = new ConcurrentHashMap<>();

    /**
     * The scope of a message of a webhook subscribed to {@code events} ({@link Webhook#getEvents()}), rendering
     * {@code wire}: the subscribed events', every game event's (cards route them to any webhook, whatever it
     * subscribes to) and the rendered event's own.
     */
    private static TemplateScope scope(String events, String wire) {
        String key = events + "|" + wire;
        TemplateScope cached = SCOPES.get(key);
        if (cached != null) {
            return cached;
        }
        List<TemplateScope> scopes = new ArrayList<>(subscribedScopes(events));
        scopes.add(TemplateCatalog.event(wire));
        TemplateScope scope = TemplateScope.union(scopes.toArray(TemplateScope[]::new));
        if (SCOPES.size() >= SCOPE_CACHE_MAX) {
            SCOPES.clear();
        }
        SCOPES.put(key, scope);
        return scope;
    }

    /**
     * The scopes a message of a webhook subscribed to {@code events} can use: those events', plus every game event's
     * ({@link OutboundEventType#gameEvent()}), which a card may route to the webhook once it is saved.
     */
    static List<TemplateScope> subscribedScopes(String events) {
        List<TemplateScope> scopes = new ArrayList<>();
        if (Webhook.ALL_EVENTS.equals(events)) {
            scopes.addAll(TemplateCatalog.allEvents());
        } else if (events != null && !events.isBlank()) {
            for (String wire : events.split(",")) {
                try {
                    scopes.add(TemplateCatalog.event(wire.trim()));
                } catch (IllegalArgumentException e) {
                    // a name saved before a rename subscribes to nothing
                }
            }
        }
        for (OutboundEventType type : OutboundEventType.values()) {
            if (type.gameEvent()) {
                scopes.add(TemplateCatalog.event(type.wireName()));
            }
        }
        return scopes;
    }

    /** The variables the event itself carries, by their template names. */
    static Map<String, String> eventVariables(OutboundEvent event) {
        Map<String, String> variables = new LinkedHashMap<>();
        switch (event.data()) {
            case OutboundData.CategoryChange change -> {
                variables.put("GAME_NAME", nullToEmpty(change.game().name()));
                variables.put("PREVIOUS_GAME_NAME", change.previous() == null ? "" : nullToEmpty(change.previous().name()));
            }
            case OutboundData.Raid raid -> {
                variables.put("RAIDER", nullToEmpty(raid.raiderDisplayName()));
                variables.put("GAMES", raid.recap().gamesText());
                variables.put("SESSION_DURATION", SessionRecap.format(raid.recap().total()));
            }
            case OutboundData.AchievementUnlocked unlocked -> variables.putAll(GameEventVariables.of(unlocked));
            case OutboundData.StatChanged changed -> variables.putAll(GameEventVariables.of(changed));
            case OutboundData.ThresholdCrossed crossed -> variables.putAll(GameEventVariables.of(crossed));
            case OutboundData.MatchEnded ended -> variables.putAll(GameEventVariables.of(ended));
            case OutboundData.LiveGameEvent live -> variables.putAll(GameEventVariables.of(live));
            case OutboundData.None none -> {
                // nothing of its own
            }
        }
        return variables;
    }

    private static String name(OutboundData.GameRef game) {
        return game == null ? "" : nullToEmpty(game.name());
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
