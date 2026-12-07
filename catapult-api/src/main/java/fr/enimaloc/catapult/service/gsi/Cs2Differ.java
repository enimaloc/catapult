package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.gameevents.GameEvent;
import fr.enimaloc.catapult.service.gameevents.Match;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static fr.enimaloc.catapult.event.outbound.OutboundEventType.*;

/**
 * What happened between two Counter-Strike 2 payloads of a member, as live events (the spec's CS2 event
 * rules). Pure: it reads only the two payloads (and the clock for the end of a match), never throws on a missing
 * section, and announces nothing for the first payload of a match, a payload of another player (spectated teammate),
 * the warmup or a mode without a real match. Its summaries are French: they are sent as is (webhooks, Twitchat).
 */
@Component
public class Cs2Differ {

    private static final Set<String> IGNORED_MODES = Set.of("deathmatch", "training", "custom");
    private static final String WARMUP = "warmup";
    private static final String LIVE = "live";
    private static final String GAMEOVER = "gameover";
    private static final String OVER = "over";
    private static final List<Integer> MULTIKILLS = List.of(3, 4, 5);

    /** Display names of the weapons, by their name in the payload without the {@code weapon_} prefix. */
    private static final Map<String, String> WEAPONS = Map.ofEntries(
            Map.entry("ak47", "AK-47"), Map.entry("m4a1", "M4A4"), Map.entry("m4a1_silencer", "M4A1-S"),
            Map.entry("awp", "AWP"), Map.entry("deagle", "Desert Eagle"), Map.entry("glock", "Glock-18"),
            Map.entry("usp_silencer", "USP-S"), Map.entry("hkp2000", "P2000"), Map.entry("p250", "P250"),
            Map.entry("fiveseven", "Five-SeveN"), Map.entry("tec9", "Tec-9"), Map.entry("cz75a", "CZ75-Auto"),
            Map.entry("elite", "Dual Berettas"), Map.entry("revolver", "R8 Revolver"),
            Map.entry("galilar", "Galil AR"), Map.entry("famas", "FAMAS"), Map.entry("sg556", "SG 553"),
            Map.entry("aug", "AUG"), Map.entry("ssg08", "SSG 08"), Map.entry("scar20", "SCAR-20"),
            Map.entry("g3sg1", "G3SG1"), Map.entry("mac10", "MAC-10"), Map.entry("mp9", "MP9"),
            Map.entry("mp7", "MP7"), Map.entry("mp5sd", "MP5-SD"), Map.entry("ump45", "UMP-45"),
            Map.entry("p90", "P90"), Map.entry("bizon", "PP-Bizon"), Map.entry("nova", "Nova"),
            Map.entry("xm1014", "XM1014"), Map.entry("mag7", "MAG-7"), Map.entry("sawedoff", "Sawed-Off"),
            Map.entry("m249", "M249"), Map.entry("negev", "Negev"), Map.entry("taser", "Zeus x27"),
            Map.entry("hegrenade", "grenade"), Map.entry("molotov", "molotov"),
            Map.entry("incgrenade", "grenade incendiaire"));

    /** How the summaries name a game mode, by its name in the payload. */
    private static final Map<String, String> MODES = Map.of("competitive", "compétitif", "premier", "Premier",
            "casual", "occasionnel", "scrimcomp2v2", "wingman", "gungameprogressive", "course aux armements");

    /** How a round was won, by the end of a {@code map.round_wins} value. */
    private static final Map<String, String> REASONS = Map.of("elimination", "elimination", "bomb", "bomb_exploded",
            "defuse", "bomb_defused", "time", "time");
    private static final Map<String, String> REASON_LABELS = Map.of("elimination", "élimination",
            "bomb_exploded", "bombe explosée", "bomb_defused", "bombe désamorcée", "time", "temps écoulé");

    private final Clock clock;

    public Cs2Differ() {
        this(Clock.systemUTC());
    }

    Cs2Differ(Clock clock) {
        this.clock = clock;
    }

    /** The events between two payloads, a match ending now without a known start. */
    public List<GameEvent> diff(JsonNode previous, JsonNode current, String memberSteamId) {
        return diff(previous, current, memberSteamId, null);
    }

    /**
     * The events between two payloads; a match ending in {@code current} started at {@code matchStartedAt} (null
     * when unknown: the match has no duration and its id takes its end instead).
     */
    public List<GameEvent> diff(JsonNode previous, JsonNode current, String memberSteamId, Instant matchStartedAt) {
        if (previous == null || current == null || !isOwnPlayer(previous, memberSteamId)
                || !isOwnPlayer(current, memberSteamId)) {
            return List.of();
        }
        if (IGNORED_MODES.contains(text(current.path("map").path("mode")))
                || WARMUP.equals(phase(current))) {
            return List.of();
        }
        if (WARMUP.equals(phase(previous)) && LIVE.equals(phase(current)) && sameMap(previous, current)) {
            // the counters start again at the end of the warmup: nothing else is told
            return List.of(matchStarted(current));
        }
        if (isNewMatch(previous, current) || GAMEOVER.equals(phase(previous))
                || !hasStats(previous) || !hasStats(current)) {
            return List.of();
        }
        return new Reading(previous, current, memberSteamId, matchStartedAt).events();
    }

    /**
     * Whether {@code current} belongs to another match than {@code previous}: no map before, another map, or a
     * counter that never goes down in a match (round, deaths, assists, MVPs) going down. Kills may go down
     * (a teamkill counts as minus one), so they do not tell.
     */
    public boolean isNewMatch(JsonNode previous, JsonNode current) {
        if (previous == null || current == null || previous.path("map").isMissingNode()) {
            return true;
        }
        if (!sameMap(previous, current)) {
            return true;
        }
        return lower(previous.path("map").path("round"), current.path("map").path("round"))
                || lower(stat(previous, "deaths"), stat(current, "deaths"))
                || lower(stat(previous, "assists"), stat(current, "assists"))
                || lower(stat(previous, "mvps"), stat(current, "mvps"));
    }

    /** Whether the payload is about the member themself (not a teammate they spectate after dying). */
    public boolean isOwnPlayer(JsonNode state, String memberSteamId) {
        return state != null && memberSteamId != null
                && memberSteamId.equals(text(state.path("player").path("steamid")));
    }

    private static boolean sameMap(JsonNode previous, JsonNode current) {
        return Objects.equals(text(previous.path("map").path("name")), text(current.path("map").path("name")));
    }

    private static boolean hasStats(JsonNode state) {
        return state.path("player").path("match_stats").isObject() && state.path("player").path("state").isObject();
    }

    private static boolean lower(JsonNode before, JsonNode after) {
        Integer was = number(before);
        Integer is = number(after);
        return was != null && is != null && is < was;
    }

    private static JsonNode stat(JsonNode state, String name) {
        return state.path("player").path("match_stats").path(name);
    }

    private static String phase(JsonNode state) {
        return text(state.path("map").path("phase"));
    }

    private static GameEvent matchStarted(JsonNode current) {
        String map = text(current.path("map").path("name"));
        String mode = text(current.path("map").path("mode"));
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("map", map);
        detail.put("mode", mode);
        StringBuilder summary = new StringBuilder("Partie lancée");
        if (map != null) {
            summary.append(" sur ").append(map);
        }
        if (mode != null) {
            summary.append(" (").append(MODES.getOrDefault(mode, mode)).append(')');
        }
        return live(MATCH_STARTED, summary.toString(), detail);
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
        return node.isString() ? parse(node.asString()) : null;
    }

    private static Integer parse(String value) {
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static int number(JsonNode node, int fallback) {
        Integer value = number(node);
        return value == null ? fallback : value;
    }

    /** One comparison of two payloads of the same match. */
    private final class Reading {

        private final JsonNode before;
        private final JsonNode after;
        private final String member;
        private final Instant matchStartedAt;
        private final String team;
        private final List<GameEvent> events = new ArrayList<>();

        Reading(JsonNode before, JsonNode after, String member, Instant matchStartedAt) {
            this.before = before;
            this.after = after;
            this.member = member;
            this.matchStartedAt = matchStartedAt;
            this.team = text(after.path("player").path("team"));
        }

        List<GameEvent> events() {
            int kills = increase("kills");
            kills(kills);
            multikills();
            if (kills > 0) {
                openingKill();
            }
            if (increase("deaths") > 0) {
                events.add(live(PLAYER_DIED, "Mort (" + score(after) + ")",
                        detail("score", score(after), "round", roundsPlayed(after) + 1)));
            }
            for (int i = 0; i < increase("assists"); i++) {
                events.add(live(ASSIST_MADE, "Assistance", Map.of()));
            }
            bomb();
            boolean roundOver = !OVER.equals(roundPhase(before)) && OVER.equals(roundPhase(after));
            if (roundOver) {
                clutch();
                round();
            }
            if (increase("mvps") > 0) {
                events.add(live(MVP_EARNED, "MVP de la manche", Map.of()));
            }
            teammateAce();
            if (GAMEOVER.equals(phase(after))) {
                events.add(new GameEvent.MatchEnded(ProviderKey.GSI, match()));
            }
            return List.copyOf(events);
        }

        private int increase(String stat) {
            Integer was = number(stat(before, stat));
            Integer is = number(stat(after, stat));
            return was == null || is == null ? 0 : Math.max(0, is - was);
        }

        private JsonNode roundKills(JsonNode state) {
            return state.path("player").path("state").path("round_kills");
        }

        /** The member's kills of this round before {@code after}: none when a new round started in between. */
        private int roundKillsBefore() {
            Integer was = number(roundKills(before));
            Integer is = number(roundKills(after));
            return was == null || is == null || is < was ? 0 : was;
        }

        private void kills(int count) {
            if (count == 0) {
                return;
            }
            Integer roundKills = number(roundKills(after));
            Integer headshotsNow = number(after.path("player").path("state").path("round_killhs"));
            Integer headshotsBefore = number(before.path("player").path("state").path("round_killhs"));
            int headshots = 0;
            if (headshotsNow != null) {
                int base = roundKillsBefore() == 0 || headshotsBefore == null ? 0 : headshotsBefore;
                headshots = Math.clamp(headshotsNow - base, 0, count);
            }
            String weapon = activeWeapon();
            for (int i = 0; i < count; i++) {
                boolean headshot = i < headshots;
                Integer rank = roundKills == null || roundKills - count + i + 1 < 1 ? null : roundKills - count + i + 1;
                StringBuilder summary = new StringBuilder("Kill");
                if (weapon != null) {
                    summary.append(' ').append(with(weapon));
                }
                if (headshot) {
                    summary.append(" (headshot)");
                }
                events.add(live(KILL_SCORED, summary.toString(),
                        detail("weapon", weapon, "headshot", headshot, "roundKill", rank)));
            }
        }

        private void multikills() {
            Integer roundKills = number(roundKills(after));
            if (roundKills == null) {
                return;
            }
            int was = roundKillsBefore();
            for (int threshold : MULTIKILLS) {
                if (was < threshold && threshold <= roundKills) {
                    String label = threshold == 5 ? "ace" : threshold + "K";
                    String summary = threshold == 5 ? "Ace dans la manche" : label + " dans la manche";
                    events.add(live(MULTIKILL_SCORED, summary, detail("kills", threshold, "label", label)));
                }
            }
        }

        /** The first kill of the round: nobody had a kill this round in {@code before} (needs {@code allplayers}). */
        private void openingKill() {
            JsonNode players = before.path("allplayers");
            if (!players.isObject() || !after.path("allplayers").isObject()) {
                return;
            }
            boolean sameRound = Objects.equals(number(before.path("map").path("round")),
                    number(after.path("map").path("round"))) && !OVER.equals(roundPhase(before));
            if (!sameRound) {
                return;
            }
            int roundKills = 0;
            for (Map.Entry<String, JsonNode> player : players.properties()) {
                roundKills += number(player.getValue().path("state").path("round_kills"), 0);
            }
            if (roundKills == 0) {
                events.add(live(OPENING_KILL, "Premier kill de la manche", detail("weapon", activeWeapon())));
            }
        }

        private void bomb() {
            String was = bombState(before);
            String is = bombState(after);
            if (is == null || is.equals(was)) {
                return;
            }
            OutboundEventType type = switch (is) {
                case "planted" -> BOMB_PLANTED;
                case "defused" -> BOMB_DEFUSED;
                case "exploded" -> BOMB_EXPLODED;
                default -> null;
            };
            if (type == null) {
                return;
            }
            String player = text(after.path("bomb").path("player"));
            if (player == null) {
                player = text(before.path("bomb").path("player"));
            }
            boolean byMember = member.equals(player);
            String by = player == null ? null : playerName(player);
            // the terrorists plant (and their bomb explodes), the counter-terrorists defuse
            String actingTeam = type == BOMB_DEFUSED ? "CT" : "T";
            String side = team == null ? null : team.equals(actingTeam) ? "own" : "enemy";
            events.add(live(type, bombSummary(type, byMember, by, side),
                    detail("byMember", byMember, "by", by, "side", side)));
        }

        private String bombSummary(OutboundEventType type, boolean byMember, String by, String side) {
            boolean own = "own".equals(side);
            return switch (type) {
                case BOMB_PLANTED -> byMember ? "Tu as posé la bombe"
                        : by != null ? by + " a posé la bombe"
                        : own ? "Ton équipe a posé la bombe" : "L'équipe adverse a posé la bombe";
                case BOMB_DEFUSED -> byMember ? "Tu as désamorcé la bombe"
                        : by != null ? by + " a désamorcé la bombe"
                        : own ? "Ton équipe a désamorcé la bombe" : "L'équipe adverse a désamorcé la bombe";
                default -> byMember ? "Ta bombe a explosé"
                        : own ? "La bombe de ton équipe a explosé" : "La bombe adverse a explosé";
            };
        }

        /** The bomb's state: the {@code bomb} section when sent (spectators), else {@code round.bomb}. */
        private String bombState(JsonNode state) {
            String bomb = text(state.path("bomb").path("state"));
            return bomb != null ? bomb : text(state.path("round").path("bomb"));
        }

        /** The member was the last alive of their team against enemies still alive, and the round is won. */
        private void clutch() {
            JsonNode players = before.path("allplayers");
            if (team == null || !players.isObject() || !team.equals(text(after.path("round").path("win_team")))) {
                return;
            }
            int enemiesAlive = 0;
            for (Map.Entry<String, JsonNode> player : players.properties()) {
                boolean alive = number(player.getValue().path("state").path("health"), 0) > 0;
                boolean teammate = team.equals(text(player.getValue().path("team")));
                if (player.getKey().equals(member)) {
                    if (!alive) {
                        return;
                    }
                } else if (teammate && alive) {
                    return;
                } else if (!teammate && alive) {
                    enemiesAlive++;
                }
            }
            if (enemiesAlive >= 1) {
                events.add(live(CLUTCH_WON, "Clutch 1 contre " + enemiesAlive, detail("against", enemiesAlive)));
            }
        }

        private void round() {
            String winner = text(after.path("round").path("win_team"));
            if (team == null || winner == null) {
                return;
            }
            boolean won = team.equals(winner);
            String score = score(after);
            int round = roundsPlayed(after);
            String reason = reason(round);
            String summary = (won ? "Manche gagnée " : "Manche perdue ") + score
                    + (reason == null ? "" : " (" + REASON_LABELS.get(reason) + ")");
            events.add(live(won ? ROUND_WON : ROUND_LOST, summary,
                    detail("score", score, "reason", reason, "round", round)));
        }

        /** How the round ended: {@code map.round_wins} for this round (or the last one), else the bomb. */
        private String reason(int round) {
            JsonNode wins = after.path("map").path("round_wins");
            String value = text(wins.path(String.valueOf(round)));
            if (value == null && wins.isObject()) {
                int last = -1;
                for (Map.Entry<String, JsonNode> win : wins.properties()) {
                    Integer key = parse(win.getKey());
                    if (key != null && key > last) {
                        last = key;
                        value = text(win.getValue());
                    }
                }
            }
            if (value != null) {
                String end = value.substring(value.lastIndexOf('_') + 1);
                if (REASONS.containsKey(end)) {
                    return REASONS.get(end);
                }
            }
            return switch (String.valueOf(text(after.path("round").path("bomb")))) {
                case "exploded" -> "bomb_exploded";
                case "defused" -> "bomb_defused";
                default -> null;
            };
        }

        private void teammateAce() {
            JsonNode players = after.path("allplayers");
            if (team == null || !players.isObject()) {
                return;
            }
            for (Map.Entry<String, JsonNode> player : players.properties()) {
                JsonNode mate = player.getValue();
                if (player.getKey().equals(member) || !team.equals(text(mate.path("team")))) {
                    continue;
                }
                Integer is = number(mate.path("state").path("round_kills"));
                Integer was = number(before.path("allplayers").path(player.getKey()).path("state").path("round_kills"));
                if (is != null && is >= 5 && (was == null || was < 5)) {
                    String name = text(mate.path("name"));
                    events.add(live(TEAMMATE_ACE, "Ace de " + (name == null ? "un coéquipier" : name),
                            detail("teammate", name)));
                }
            }
        }

        private Match match() {
            JsonNode map = after.path("map");
            int own = ownScore(after);
            int enemy = enemyScore(after);
            String result = own > enemy ? "win" : own < enemy ? "loss" : "draw";
            String mapName = text(map.path("name"));
            Instant endedAt = clock.instant();
            Instant startedAt = matchStartedAt;
            Integer duration = startedAt == null ? null
                    : (int) Math.max(0, Duration.between(startedAt, endedAt).toSeconds());
            String score = own + "-" + enemy;
            String summary = switch (result) {
                case "win" -> "Partie gagnée ";
                case "loss" -> "Partie perdue ";
                default -> "Partie nulle ";
            } + score + (mapName == null ? "" : " sur " + mapName);
            Map<String, Object> detail = detail("score", score,
                    "kills", number(stat(after, "kills")), "deaths", number(stat(after, "deaths")),
                    "assists", number(stat(after, "assists")), "mvps", number(stat(after, "mvps")),
                    "map", mapName, "mode", text(map.path("mode")));
            String id = mapName + ":" + (startedAt == null ? endedAt : startedAt);
            return new Match(id, startedAt, endedAt, result, duration, summary, detail);
        }

        private String roundPhase(JsonNode state) {
            return text(state.path("round").path("phase"));
        }

        private int ownScore(JsonNode state) {
            return number(teamNode(state, team).path("score"), 0);
        }

        private int enemyScore(JsonNode state) {
            return number(teamNode(state, "CT".equals(team) ? "T" : "CT").path("score"), 0);
        }

        private JsonNode teamNode(JsonNode state, String side) {
            return state.path("map").path("CT".equals(side) ? "team_ct" : "team_t");
        }

        /** The score, the member's side first ({@code 7-5}). */
        private String score(JsonNode state) {
            return ownScore(state) + "-" + enemyScore(state);
        }

        /** The rounds played, from the two scores (the round number does not say whether it is counted yet). */
        private int roundsPlayed(JsonNode state) {
            return number(state.path("map").path("team_ct").path("score"), 0)
                    + number(state.path("map").path("team_t").path("score"), 0);
        }

        private String activeWeapon() {
            for (Map.Entry<String, JsonNode> weapon : after.path("player").path("weapons").properties()) {
                if ("active".equals(text(weapon.getValue().path("state")))) {
                    return weaponName(text(weapon.getValue().path("name")));
                }
            }
            return null;
        }

        private String playerName(String steamId) {
            String name = text(after.path("allplayers").path(steamId).path("name"));
            if (name == null) {
                name = text(before.path("allplayers").path(steamId).path("name"));
            }
            if (name == null && steamId.equals(member)) {
                name = text(after.path("player").path("name"));
            }
            return name;
        }
    }

    private static String weaponName(String raw) {
        if (raw == null) {
            return null;
        }
        String name = raw.startsWith("weapon_") ? raw.substring("weapon_".length()) : raw;
        if (name.startsWith("knife") || name.equals("bayonet")) {
            return "couteau";
        }
        return WEAPONS.getOrDefault(name, name);
    }

    /** The weapon a kill was made with, after the French preposition and article it takes. */
    private static String with(String weapon) {
        return switch (weapon) {
            case "grenade", "grenade incendiaire" -> "à la " + weapon;
            case "Dual Berettas" -> "aux " + weapon;
            default -> "AEIOUaeiou".indexOf(weapon.charAt(0)) >= 0 ? "à l'" + weapon : "au " + weapon;
        };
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
