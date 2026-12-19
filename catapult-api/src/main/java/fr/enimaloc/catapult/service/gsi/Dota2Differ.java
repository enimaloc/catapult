package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.gameevents.GameEvent;
import fr.enimaloc.catapult.service.gameevents.Match;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static fr.enimaloc.catapult.event.outbound.OutboundEventType.*;

/**
 * What happened between Dota 2 payloads of a member, as live events (the spec's Dota 2 event rules).
 * <p>
 * A payload counts only when it comes from the member's own game client: its {@code provider.steamid} and
 * {@code player.steamid}, when the game sends them, are the member's. While playing, the {@code player} and
 * {@code hero} blocks are the member's own, so their counters (kills, streaks, deaths, assists, levels, items,
 * buyback) are compared with {@code previousOwn}, the last payload showing them; the match events (start, Roshan,
 * aegis, tips, buildings, end) are compared with {@code previousAny}, the last payload of the client.
 * <p>
 * Pure: it reads only the payloads (and the clock for the end of a match), never throws on a missing section, and
 * announces nothing for the first payload of a match (a new {@code map.matchid}), before the horn or after the match
 * ended, nor for a match the member only watches (no payload of this match shows their own player). A counter rising
 * by more than {@link GsiLimits#MAX_COUNTER_STEP} in one payload tells nothing, a level outside 1..30 neither, and one
 * payload gives at most {@link GsiLimits#MAX_EVENTS} events (the client is the member's: its numbers are not
 * trusted). Its summaries are French: they are sent as is (webhooks, Twitchat).
 */
@Component
public class Dota2Differ implements GsiDiffer {

    static final String IN_PROGRESS = "DOTA_GAMERULES_STATE_GAME_IN_PROGRESS";
    static final String PRE_GAME = "DOTA_GAMERULES_STATE_PRE_GAME";

    /** Items used up or bought over and over, never told as a purchase. */
    static final Set<String> CONSUMABLES = Set.of("item_tango", "item_flask", "item_clarity",
            "item_enchanted_mango", "item_faerie_fire", "item_ward_observer", "item_ward_sentry",
            "item_ward_dispenser", "item_tpscroll", "item_smoke_of_deceit", "item_dust", "item_bottle",
            "item_blood_grenade", "item_famango", "item_great_famango", "item_greater_famango");

    /** Items Roshan drops: they appear in the inventory without being bought. */
    private static final Set<String> DROPS = Set.of("item_aegis", "item_cheese", "item_refresher_shard",
            "item_aghanims_shard_roshan", "item_ultimate_scepter_roshan", "item_roshans_banner");

    private static final List<String> STREAKS = List.of("Killing Spree", "Dominating", "Mega Kill", "Unstoppable",
            "Wicked Sick", "Monster Kill", "Godlike", "Beyond Godlike");
    private static final int FIRST_STREAK = 3;
    private static final Map<Integer, String> MULTIKILLS = Map.of(2, "Double kill", 3, "Triple kill",
            4, "Ultra kill", 5, "Rampage");
    private static final Set<Integer> ULTIMATE_LEVELS = Set.of(6, 12, 18);
    private static final int MAX_LEVEL = 30;
    /** The most game seconds between two payloads for the kills they add up to be one multikill. */
    private static final int MULTIKILL_WINDOW_SECONDS = 2;
    private static final int INVENTORY_SLOTS = 9;
    private static final int STASH_SLOTS = 6;

    /** Display names of the heroes whose internal name says something else, without {@code npc_dota_hero_}. */
    private static final Map<String, String> HEROES = Map.ofEntries(
            Map.entry("antimage", "Anti-Mage"), Map.entry("nevermore", "Shadow Fiend"), Map.entry("zuus", "Zeus"),
            Map.entry("obsidian_destroyer", "Outworld Destroyer"), Map.entry("wisp", "Io"),
            Map.entry("magnataur", "Magnus"), Map.entry("furion", "Nature's Prophet"),
            Map.entry("skeleton_king", "Wraith King"), Map.entry("rattletrap", "Clockwerk"),
            Map.entry("shredder", "Timbersaw"), Map.entry("windrunner", "Windranger"),
            Map.entry("vengefulspirit", "Vengeful Spirit"), Map.entry("queenofpain", "Queen of Pain"),
            Map.entry("doom_bringer", "Doom"), Map.entry("necrolyte", "Necrophos"),
            Map.entry("life_stealer", "Lifestealer"), Map.entry("treant", "Treant Protector"),
            Map.entry("centaur", "Centaur Warrunner"), Map.entry("abyssal_underlord", "Underlord"));

    /** Display names of the items whose internal name says something else, without {@code item_}. */
    private static final Map<String, String> ITEMS = Map.ofEntries(
            Map.entry("ultimate_scepter", "Aghanim's Scepter"), Map.entry("aghanims_shard", "Aghanim's Shard"),
            Map.entry("travel_boots", "Boots of Travel"), Map.entry("blink", "Blink Dagger"),
            Map.entry("cyclone", "Eul's Scepter of Divinity"), Map.entry("sheepstick", "Scythe of Vyse"),
            Map.entry("manta", "Manta Style"), Map.entry("bfury", "Battle Fury"),
            Map.entry("invis_sword", "Shadow Blade"), Map.entry("branches", "Iron Branch"),
            Map.entry("greater_crit", "Daedalus"), Map.entry("lesser_crit", "Crystalys"),
            Map.entry("basher", "Skull Basher"), Map.entry("heart", "Heart of Tarrasque"),
            Map.entry("assault", "Assault Cuirass"));

    private static final Pattern TOWER = Pattern.compile("tower(\\d)(?:_(top|mid|bot))?");
    private static final Pattern BARRACKS = Pattern.compile("rax_(melee|range)_(top|mid|bot)");
    private static final Map<String, String> LANES = Map.of("top", "haut", "mid", "milieu", "bot", "bas");

    private final Clock clock;

    public Dota2Differ() {
        this(Clock.systemUTC());
    }

    Dota2Differ(Clock clock) {
        this.clock = clock;
    }

    @Override
    public List<GameEvent> diff(JsonNode previousOwn, JsonNode previousAny, JsonNode current, String memberSteamId,
                                Instant matchStartedAt) {
        if (previousAny == null || current == null || !isOwnClient(previousAny, memberSteamId)
                || !isOwnClient(current, memberSteamId)) {
            return List.of();
        }
        String matchId = matchId(current);
        if (matchId == null || !matchId.equals(matchId(previousAny)) || winTeam(previousAny) != null) {
            // a new match is a reference; a match already over was told
            return List.of();
        }
        JsonNode own = previousOwn != null && isOwnClient(previousOwn, memberSteamId) && isOwnPlayer(previousOwn)
                && matchId.equals(matchId(previousOwn)) ? previousOwn : null;
        if (own == null && !isOwnPlayer(current)) {
            // a match the member watches (or casts), not one they play
            return List.of();
        }
        return new Reading(own, previousAny, current, matchId, matchStartedAt).events();
    }

    /** Whether the payload comes from the member's client: the steam ids the game sends, if any, are the member's. */
    @Override
    public boolean isOwnClient(JsonNode state, String memberSteamId) {
        if (state == null || memberSteamId == null) {
            return false;
        }
        String provider = text(state.path("provider").path("steamid"));
        String player = text(state.path("player").path("steamid"));
        return (provider == null || provider.equals(memberSteamId)) && (player == null || player.equals(memberSteamId));
    }

    /** Whether the payload shows a player of their own (a spectator's payload shows teams of players instead). */
    public boolean isOwnPlayer(JsonNode state) {
        return state != null && number(state.path("player").path("kills")) != null;
    }

    /** Whether the payload shows a player of their own; whose client it is, is {@link #isOwnClient}'s question. */
    @Override
    public boolean isOwnPlayer(JsonNode state, String memberSteamId) {
        return isOwnPlayer(state);
    }

    /** Whether {@code current} belongs to another match than {@code previous}: another (or no) {@code map.matchid}. */
    @Override
    public boolean isNewMatch(JsonNode previous, JsonNode current) {
        if (previous == null || current == null) {
            return true;
        }
        String matchId = matchId(current);
        return matchId == null || !matchId.equals(matchId(previous));
    }

    private static String matchId(JsonNode state) {
        return text(state.path("map").path("matchid"));
    }

    private static String gameState(JsonNode state) {
        return text(state.path("map").path("game_state"));
    }

    private static boolean inProgress(JsonNode state) {
        return state != null && IN_PROGRESS.equals(gameState(state));
    }

    /** Whether the heroes are on the map: before the horn (buying, levelling) or after it. */
    private static boolean onMap(JsonNode state) {
        return inProgress(state) || state != null && PRE_GAME.equals(gameState(state));
    }

    /** The winner, {@code radiant} or {@code dire}; null while the match goes on. */
    private static String winTeam(JsonNode state) {
        String team = text(state.path("map").path("win_team"));
        return "radiant".equals(team) || "dire".equals(team) ? team : null;
    }

    private static GameEvent live(OutboundEventType type, String summary, Map<String, Object> detail) {
        return new GameEvent.LiveEvent(ProviderKey.GSI, type, summary, detail);
    }

    private static String text(JsonNode node) {
        return node.isValueNode() && !node.isNull() ? node.asString() : null;
    }

    private static Integer number(JsonNode node) {
        if (node.isNumber()) {
            return node.intValue();
        }
        if (!node.isString()) {
            return null;
        }
        try {
            return Integer.valueOf(node.asString().trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Boolean bool(JsonNode node) {
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        String value = text(node);
        return "true".equals(value) ? Boolean.TRUE : "false".equals(value) ? Boolean.FALSE : null;
    }

    /** One comparison of a payload with the previous ones of the same match. */
    private final class Reading {

        /** The member's last own payload of this match; null when unknown (no player event then). */
        private final JsonNode own;
        /** The last payload of the member's client. */
        private final JsonNode before;
        private final JsonNode after;
        private final String matchId;
        private final Instant matchStartedAt;
        /** The payload showing the member now: the current one, else their last own one. */
        private final JsonNode self;
        private final List<GameEvent> events = new ArrayList<>();

        Reading(JsonNode own, JsonNode before, JsonNode after, String matchId, Instant matchStartedAt) {
            this.own = own;
            this.before = before;
            this.after = after;
            this.matchId = matchId;
            this.matchStartedAt = matchStartedAt;
            this.self = isOwnPlayer(after) ? after : own;
        }

        List<GameEvent> events() {
            if (!inProgress(before) && inProgress(after)) {
                String hero = heroName();
                events.add(live(MATCH_STARTED, hero == null ? "Partie lancée" : "Partie lancée avec " + hero,
                        detail("hero", hero)));
            }
            boolean playing = own != null && isOwnPlayer(after);
            // fights count from the horn on; the payload ending the match still tells its last moments
            if (playing && (inProgress(own) || inProgress(after))) {
                int deaths = increase(own.path("player").path("deaths"), after.path("player").path("deaths"));
                kills(deaths > 0);
                repeat(deaths, PLAYER_DIED, "Mort");
                repeat(increase(own.path("player").path("assists"), after.path("player").path("assists")),
                        ASSIST_MADE, "Assistance");
            }
            // purchases and levels count from the pre-game on
            if (playing && (onMap(own) || onMap(after))) {
                levels();
                items();
            }
            if (playing && (inProgress(own) || inProgress(after))) {
                buyback();
            }
            if (inProgress(before) || inProgress(after)) {
                gameEvents();
                buildings();
            }
            String winner = winTeam(after);
            if (winner != null) {
                events.add(new GameEvent.MatchEnded(ProviderKey.GSI, match(winner)));
            }
            return GsiLimits.capped(events);
        }

        private int increase(JsonNode was, JsonNode is) {
            return GsiLimits.step(number(was), number(is));
        }

        private void repeat(int count, OutboundEventType type, String summary) {
            for (int i = 0; i < count; i++) {
                events.add(live(type, summary, Map.of()));
            }
        }

        /**
         * The kills, the multikill and the streak thresholds. A death in the same payload ended the previous streak:
         * the kills are ranked from the current {@code kill_streak} down, those before the death are not ranked.
         * <p>
         * A multikill is told only when its kills land in one payload at most
         * {@value #MULTIKILL_WINDOW_SECONDS} game seconds after the previous one: the game sends no kill times, so
         * kills spread over several payloads are never a multikill (a known gap: most multikills are missed).
         */
        private void kills(boolean died) {
            JsonNode player = after.path("player");
            int count = increase(own.path("player").path("kills"), player.path("kills"));
            Integer streak = number(player.path("kill_streak"));
            for (int i = 0; i < count; i++) {
                long place = streak == null ? 0 : (long) streak - count + i + 1;
                Integer rank = place < 1 || place > streak ? null : (int) place;
                String summary = rank == null || rank < 2 ? "Kill" : "Kill (série de " + rank + ")";
                events.add(live(KILL_SCORED, summary, detail("streak", rank)));
            }
            if (count >= 2 && closeInTime()) {
                // Dota tells only the highest of them
                int kills = Math.min(count, 5);
                String label = MULTIKILLS.get(kills);
                events.add(live(MULTIKILL_SCORED, kills == 5 ? label + " !" : label,
                        detail("kills", kills, "label", label)));
            }
            if (streak == null) {
                return;
            }
            Integer previous = number(own.path("player").path("kill_streak"));
            int was = died || previous == null || previous > streak ? 0 : previous;
            for (int i = 0; i < STREAKS.size(); i++) {
                int threshold = FIRST_STREAK + i;
                // the last label stands for every streak from 10 on: told once, when 10 is reached
                if (was < threshold && threshold <= streak) {
                    String label = STREAKS.get(i);
                    events.add(live(KILLSTREAK_REACHED, label + " (série de " + threshold + ")",
                            detail("streak", threshold, "label", label)));
                }
            }
        }

        private boolean closeInTime() {
            Integer was = number(own.path("map").path("clock_time"));
            Integer is = number(after.path("map").path("clock_time"));
            if (was == null || is == null) {
                return false;
            }
            long elapsed = (long) is - was;
            return elapsed >= 0 && elapsed <= MULTIKILL_WINDOW_SECONDS;
        }

        private void levels() {
            Integer was = number(own.path("hero").path("level"));
            Integer is = number(after.path("hero").path("level"));
            if (was == null || is == null || was < 1 || is > MAX_LEVEL) {
                return;
            }
            for (int level = was + 1; level <= is; level++) {
                boolean ultimate = ULTIMATE_LEVELS.contains(level);
                events.add(live(HERO_LEVEL_UP, "Niveau " + level + (ultimate ? " (ultime)" : ""),
                        detail("level", level, "ultimate", ultimate)));
            }
        }

        /**
         * Items that appear in the inventory or the stash while gold was spent, an item moved between slots counting
         * once: an item back from the courier, picked up or passed by a teammate costs no gold. Neutral items are
         * found, never bought.
         */
        private void items() {
            if (!own.path("items").isObject() || !after.path("items").isObject()) {
                return;
            }
            Integer goldBefore = number(own.path("player").path("gold"));
            Integer goldAfter = number(after.path("player").path("gold"));
            if (goldBefore == null || goldAfter == null || goldAfter >= goldBefore) {
                return;
            }
            Set<String> neutral = new HashSet<>();
            neutralItems(own, neutral);
            neutralItems(after, neutral);
            Map<String, Integer> held = new HashMap<>();
            for (String item : bought(own)) {
                held.merge(item, 1, Integer::sum);
            }
            for (String item : bought(after)) {
                if (neutral.contains(item)) {
                    continue;
                }
                if (held.getOrDefault(item, 0) > 0) {
                    held.merge(item, -1, Integer::sum);
                } else {
                    String name = itemName(item);
                    events.add(live(ITEM_PURCHASED, "Objet acheté : " + name, detail("item", name)));
                }
            }
        }

        private List<String> bought(JsonNode state) {
            JsonNode items = state.path("items");
            List<String> names = new ArrayList<>();
            for (int i = 0; i < INVENTORY_SLOTS + STASH_SLOTS; i++) {
                String slot = i < INVENTORY_SLOTS ? "slot" + i : "stash" + (i - INVENTORY_SLOTS);
                String name = text(items.path(slot).path("name"));
                if (name != null && name.startsWith("item_") && !name.startsWith("item_recipe_")
                        && !CONSUMABLES.contains(name) && !DROPS.contains(name)) {
                    names.add(name);
                }
            }
            return names;
        }

        /** The neutral items of a payload: its {@code neutral*} item slots and its {@code neutralitems} section. */
        private void neutralItems(JsonNode state, Set<String> names) {
            for (Map.Entry<String, JsonNode> slot : state.path("items").properties()) {
                if (slot.getKey().startsWith("neutral")) {
                    String name = text(slot.getValue().path("name"));
                    if (name != null) {
                        names.add(name);
                    }
                }
            }
            itemNames(state.path("neutralitems"), names, 0);
        }

        private void itemNames(JsonNode node, Set<String> names, int depth) {
            if (depth > 6) {
                return;
            }
            if (node.isContainer()) {
                node.values().forEach(child -> itemNames(child, names, depth + 1));
            } else {
                String value = text(node);
                if (value != null && value.startsWith("item_")) {
                    names.add(value);
                }
            }
        }

        /** A buyback: the cooldown starts while the hero was dead. */
        private void buyback() {
            JsonNode was = own.path("hero");
            Integer cooldownBefore = number(was.path("buyback_cooldown"));
            Integer cooldownAfter = number(after.path("hero").path("buyback_cooldown"));
            if (Boolean.FALSE.equals(bool(was.path("alive"))) && cooldownBefore != null && cooldownBefore <= 0
                    && cooldownAfter != null && cooldownAfter > 0) {
                events.add(live(BUYBACK_USED, "Buyback", Map.of()));
            }
        }

        /** The new entries of {@code events} (Roshan, aegis, tips), or Roshan's state when the section is absent. */
        private void gameEvents() {
            JsonNode list = after.path("events");
            if (!list.isArray()) {
                String was = text(before.path("roshan").path("state"));
                String is = text(after.path("roshan").path("state"));
                if ("alive".equals(was) && is != null && !"alive".equals(is)) {
                    events.add(live(ROSHAN_KILLED, "Roshan tué", detail("team", null)));
                }
                return;
            }
            Set<JsonNode> seen = new HashSet<>();
            before.path("events").values().forEach(seen::add);
            Integer member = memberId();
            for (JsonNode event : list.values()) {
                if (!seen.add(event)) {
                    continue;
                }
                switch (String.valueOf(text(event.path("event_type")))) {
                    case "roshan_killed" -> {
                        String team = text(event.path("killed_by_team"));
                        if (team == null) {
                            team = text(event.path("team"));
                        }
                        events.add(live(ROSHAN_KILLED, team == null ? "Roshan tué" : "Roshan tué par " + side(team),
                                detail("team", team)));
                    }
                    case "aegis_picked_up" -> {
                        if (member != null && member.equals(number(event.path("player_id")))) {
                            Boolean snatched = bool(event.path("snatched"));
                            events.add(live(AEGIS_PICKED_UP,
                                    Boolean.TRUE.equals(snatched) ? "Aegis volé" : "Aegis récupéré",
                                    detail("snatched", snatched)));
                        }
                    }
                    case "tip" -> {
                        if (member != null && member.equals(number(event.path("receiver_player_id")))) {
                            String from = playerName(number(event.path("sender_player_id")));
                            Map<String, Object> detail = new LinkedHashMap<>();
                            if (from != null) {
                                detail.put("from", from);
                            }
                            detail.put("amount", number(event.path("tip_amount")));
                            events.add(live(TIP_RECEIVED, from == null ? "Pourboire reçu" : "Pourboire reçu de " + from,
                                    detail));
                        }
                    }
                    default -> {
                        // other events (courier, bounty runes...) are not told
                    }
                }
            }
        }

        /**
         * The name of the player with this id, when the payload lists the players ({@code player.team2.player3}),
         * else their hero's; null when the payload shows only the member.
         */
        private String playerName(Integer id) {
            if (id == null) {
                return null;
            }
            String key = "player" + id;
            for (Map.Entry<String, JsonNode> team : after.path("player").properties()) {
                String name = text(team.getValue().path(key).path("name"));
                if (name != null) {
                    return name;
                }
            }
            for (Map.Entry<String, JsonNode> team : after.path("hero").properties()) {
                String hero = text(team.getValue().path(key).path("name"));
                if (hero != null) {
                    return displayName(hero, "npc_dota_hero_", HEROES);
                }
            }
            return null;
        }

        /** The member's player id in {@code events}: {@code player.player_id}, else {@code player.player_slot}. */
        private Integer memberId() {
            if (self == null) {
                return null;
            }
            Integer id = number(self.path("player").path("player_id"));
            return id != null ? id : number(self.path("player").path("player_slot"));
        }

        /** The towers and barracks of the member's team gone or down to 0 HP; the ancient is the match end. */
        private void buildings() {
            String team = self == null ? null : text(self.path("player").path("team_name"));
            if (team == null) {
                return;
            }
            JsonNode was = before.path("buildings").path(team);
            JsonNode is = after.path("buildings").path(team);
            if (!was.isObject() || !is.isObject()) {
                return;
            }
            for (Map.Entry<String, JsonNode> building : was.properties()) {
                Integer health = number(building.getValue().path("health"));
                String name = buildingName(building.getKey());
                if (name == null || health == null || health <= 0) {
                    continue;
                }
                JsonNode now = is.path(building.getKey());
                Integer left = number(now.path("health"));
                if (now.isMissingNode() || left != null && left <= 0) {
                    events.add(live(BUILDING_LOST, "Bâtiment perdu : " + name, detail("building", name)));
                }
            }
        }

        private Match match(String winner) {
            String team = self == null ? null : text(self.path("player").path("team_name"));
            String result = team == null ? null : team.equals(winner) ? "win" : "loss";
            String summary = result == null ? "Partie terminée" : "win".equals(result) ? "Partie gagnée"
                    : "Partie perdue";
            Integer clockTime = number(after.path("map").path("clock_time"));
            Integer duration = clockTime == null || clockTime < 0 ? null : clockTime;
            Instant endedAt = clock.instant();
            Instant startedAt = matchStartedAt != null ? matchStartedAt
                    : duration == null ? null : endedAt.minusSeconds(duration);
            JsonNode player = self == null ? null : self.path("player");
            Map<String, Object> detail = detail(
                    "kills", player == null ? null : number(player.path("kills")),
                    "deaths", player == null ? null : number(player.path("deaths")),
                    "assists", player == null ? null : number(player.path("assists")),
                    "hero", heroName());
            return new Match("dota2:" + matchId, startedAt, endedAt, result, duration, summary, detail);
        }

        private String heroName() {
            String name = text(after.path("hero").path("name"));
            if (name == null && own != null) {
                name = text(own.path("hero").path("name"));
            }
            return name == null ? null : displayName(name, "npc_dota_hero_", HEROES);
        }
    }

    private static String side(String team) {
        return switch (team) {
            case "radiant" -> "Radiant";
            case "dire" -> "Dire";
            default -> team;
        };
    }

    static String itemName(String raw) {
        return displayName(raw, "item_", ITEMS);
    }

    /** {@code dota_goodguys_tower1_top} → {@code Tour T1 (haut)}; null for a building that is not told. */
    static String buildingName(String raw) {
        if (raw.contains("fort")) {
            return null;
        }
        Matcher tower = TOWER.matcher(raw);
        if (tower.find()) {
            String lane = tower.group(2);
            return "Tour T" + tower.group(1) + (lane == null ? "" : " (" + LANES.get(lane) + ")");
        }
        Matcher barracks = BARRACKS.matcher(raw);
        if (barracks.find()) {
            return ("melee".equals(barracks.group(1)) ? "Caserne de mêlée" : "Caserne à distance")
                    + " (" + LANES.get(barracks.group(2)) + ")";
        }
        return null;
    }

    /** An internal name shown to people: a known one, else its words capitalized ({@code black_king_bar}). */
    private static String displayName(String raw, String prefix, Map<String, String> known) {
        String name = raw.startsWith(prefix) ? raw.substring(prefix.length()) : raw;
        if (known.containsKey(name)) {
            return known.get(name);
        }
        StringBuilder words = new StringBuilder();
        for (String word : name.split("_")) {
            if (word.isEmpty()) {
                continue;
            }
            if (!words.isEmpty()) {
                words.append(' ');
            }
            boolean small = !words.isEmpty() && Set.of("of", "the", "and").contains(word);
            words.append(small ? word : word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1));
        }
        return words.toString();
    }

    /** A detail map from key/value pairs, keeping nulls (a field the game did not send) and their order. */
    private static Map<String, Object> detail(Object... pairs) {
        Map<String, Object> detail = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            detail.put((String) pairs[i], pairs[i + 1]);
        }
        return detail;
    }
}
