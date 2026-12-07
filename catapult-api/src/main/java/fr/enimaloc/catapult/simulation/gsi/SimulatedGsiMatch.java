package fr.enimaloc.catapult.simulation.gsi;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GetterConfig;
import fr.enimaloc.catapult.service.gsi.GsiGame;
import fr.enimaloc.catapult.service.gsi.GsiIngestService;
import fr.enimaloc.catapult.service.gsi.GsiTokenService;
import fr.enimaloc.catapult.simulation.SimulationActions;
import fr.enimaloc.catapult.simulation.SimulationRegistry;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * A scripted CS2 or Dota 2 match played by the simulated member: one Game State Integration payload every
 * {@value #PERIOD_SECONDS} seconds, handed to {@link GsiIngestService#receive} (the one real entry point, with the
 * member's own token in {@code auth.token}), so the differs, the routing and the destinations all run for real. A
 * scripted match tells every type of its game at least once and then ends.
 * <p>
 * The member must be live with the game detected for the events to go out: starting a match sets the simulated
 * Steam presence of the game and, when the channel is not live, puts it live; the bot and the {@code game-events}
 * experiment stay as the account has them. Only under the simulation.
 */
@Slf4j
@Component
@ConditionalOnBooleanProperty("catapult.simulation.enabled")
public class SimulatedGsiMatch {

    /** Seconds between two payloads, as a game client sends them. */
    static final int PERIOD_SECONDS = 2;

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String[] CT_MATES = {"76561198000009001", "76561198000009002", "76561198000009003",
            "76561198000009004"};
    private static final String[] TERRORISTS = {"76561198000009101", "76561198000009102", "76561198000009103",
            "76561198000009104", "76561198000009105"};

    private final GsiIngestService ingest;
    private final GsiTokenService tokens;
    private final SimulationActions actions;
    private final SimulationRegistry registry;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "simulated-gsi-match");
        thread.setDaemon(true);
        return thread;
    });
    private final Map<UUID, ScheduledFuture<?>> running = new ConcurrentHashMap<>();

    public SimulatedGsiMatch(GsiIngestService ingest, GsiTokenService tokens, SimulationActions actions,
                             SimulationRegistry registry) {
        this.ingest = ingest;
        this.tokens = tokens;
        this.actions = actions;
        this.registry = registry;
    }

    /**
     * Plays a match of {@code game} for {@code user}, replacing the one already running for them.
     *
     * @throws IllegalStateException for an account without a Steam id, or when the channel cannot be put live
     */
    public void start(UserAccount user, GsiGame game) {
        String steamId = user.getSteamId();
        if (steamId == null || steamId.isBlank()) {
            throw new IllegalStateException("This account has no Steam id: link a Steam account to play a match");
        }
        stop(user);
        if (!registry.data(user.getId()).live()) {
            actions.setLive(user, true);
        }
        actions.play(user, GetterConfig.Provider.STEAM, game.appId(),
                game == GsiGame.CS2 ? "Counter-Strike 2" : "Dota 2");
        List<JsonNode> script = script(game, steamId);
        int[] next = {0};
        ScheduledFuture<?>[] self = new ScheduledFuture<?>[1];
        Runnable tick = () -> {
            try {
                if (next[0] >= script.size()) {
                    running.remove(user.getId(), self[0]);
                    self[0].cancel(false);
                    return;
                }
                ObjectNode payload = (ObjectNode) script.get(next[0]++).deepCopy();
                String token = tokens.current(user).orElseGet(() -> tokens.regenerate(user));
                payload.putObject("auth").put("token", token);
                ingest.receive(JSON.writeValueAsBytes(payload));
            } catch (RuntimeException e) {
                log.warn("Simulated {} match payload failed", game.slug(), e);
            }
        };
        synchronized (running) {
            self[0] = scheduler.scheduleWithFixedDelay(tick, PERIOD_SECONDS, PERIOD_SECONDS, TimeUnit.SECONDS);
            running.put(user.getId(), self[0]);
        }
    }

    /** Stops the match running for {@code user}, if any. */
    public void stop(UserAccount user) {
        ScheduledFuture<?> future = running.remove(user.getId());
        if (future != null) {
            future.cancel(false);
        }
    }

    @PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
    }

    /** The payloads of one match of {@code game}, without {@code auth}, for the member {@code steamId}. */
    public static List<JsonNode> script(GsiGame game, String steamId) {
        return switch (game) {
            case CS2 -> Cs2Script.build(steamId);
            case DOTA2 -> Dota2Script.build(steamId);
        };
    }

    // ------------------------------------------------------------------ CS2

    /** The state of a simulated CS2 match: a step changes it, then a payload is taken. */
    private static final class Cs2Script {

        private record Player(String name, String team, int[] state) {
            // state: health, round kills
        }

        private final String member;
        private final Map<String, Player> players = new LinkedHashMap<>();
        private String phase = "warmup";
        private String roundPhase = "freezetime";
        private String winTeam;
        private String bomb;
        private String bombPlayer;
        private int round;
        private int ctScore;
        private int tScore;
        private final Map<String, String> roundWins = new LinkedHashMap<>();
        private int kills;
        private int deaths;
        private int assists;
        private int mvps;
        private int roundKillHeadshots;

        private Cs2Script(String member) {
            this.member = member;
            players.put(member, new Player("Simu", "CT", new int[]{100, 0}));
            for (int i = 0; i < CT_MATES.length; i++) {
                players.put(CT_MATES[i], new Player("Mate" + (i + 1), "CT", new int[]{100, 0}));
            }
            for (int i = 0; i < TERRORISTS.length; i++) {
                players.put(TERRORISTS[i], new Player("Rival" + (i + 1), "T", new int[]{100, 0}));
            }
        }

        static List<JsonNode> build(String member) {
            Cs2Script sim = new Cs2Script(member);
            String e1 = TERRORISTS[0];
            String e2 = TERRORISTS[1];
            String e3 = TERRORISTS[2];
            String e4 = TERRORISTS[3];
            String mate = CT_MATES[0];
            List<Consumer<Cs2Script>> steps = new ArrayList<>();
            // warmup, then the match goes live
            steps.add(s -> { });
            steps.add(s -> { });
            steps.add(s -> s.phase = "live");
            // round 1: an opening kill, a triple, an assist, a plant, a defuse, an MVP
            steps.add(s -> s.roundPhase = "live");
            steps.add(s -> s.memberKills(1, 1, e1));
            steps.add(s -> {
                s.memberKills(3, 3, e2, e3);
                s.assists++;
            });
            steps.add(s -> s.plant(e4));
            steps.add(s -> s.bomb("defused", member));
            steps.add(s -> s.endRound("CT", "ct_win_defuse", true));
            // round 2: the member dies, the bomb goes off, the round is lost
            steps.add(Cs2Script::nextRound);
            steps.add(s -> s.roundPhase = "live");
            steps.add(s -> {
                s.deaths++;
                s.players.get(member).state[0] = 0;
            });
            steps.add(s -> s.plant(e1));
            steps.add(s -> s.bomb("exploded", e1));
            steps.add(s -> s.endRound("T", "t_win_bomb", false));
            // round 3: a clutch, the last of the team against two
            steps.add(Cs2Script::nextRound);
            steps.add(s -> s.roundPhase = "live");
            steps.add(s -> {
                for (String id : CT_MATES) {
                    s.players.get(id).state[0] = 0;
                }
                for (String id : new String[]{e3, e4, TERRORISTS[4]}) {
                    s.players.get(id).state[0] = 0;
                }
                s.players.get(e1).state[1] = 2;
                s.players.get(e2).state[1] = 2;
            });
            steps.add(s -> {
                s.memberKills(5, 2, e1, e2);
                s.endRound("CT", "ct_win_elimination", false);
            });
            // round 4: a teammate makes an ace
            steps.add(Cs2Script::nextRound);
            steps.add(s -> s.roundPhase = "live");
            steps.add(s -> {
                s.players.get(mate).state[1] = 5;
                for (String id : TERRORISTS) {
                    s.players.get(id).state[0] = 0;
                }
            });
            steps.add(s -> s.endRound("CT", "ct_win_elimination", false));
            // round 5: won, and the match is over
            steps.add(Cs2Script::nextRound);
            steps.add(s -> {
                s.phase = "gameover";
                s.endRound("CT", "ct_win_time", false);
            });

            List<JsonNode> payloads = new ArrayList<>();
            for (Consumer<Cs2Script> step : steps) {
                step.accept(sim);
                payloads.add(sim.payload());
            }
            return payloads;
        }

        private void memberKills(int total, int roundKills, String... victims) {
            kills = total;
            roundKillHeadshots = 1;
            players.get(member).state[1] = roundKills;
            for (String victim : victims) {
                players.get(victim).state[0] = 0;
            }
        }

        private void plant(String by) {
            bomb("planted", by);
        }

        private void bomb(String state, String by) {
            bomb = state;
            bombPlayer = by;
        }

        private void endRound(String winner, String reason, boolean mvp) {
            roundPhase = "over";
            winTeam = winner;
            if ("CT".equals(winner)) {
                ctScore++;
            } else {
                tScore++;
            }
            roundWins.put(String.valueOf(ctScore + tScore), reason);
            if (mvp) {
                mvps++;
            }
        }

        private void nextRound() {
            round++;
            roundPhase = "freezetime";
            winTeam = null;
            bomb = null;
            bombPlayer = null;
            roundKillHeadshots = 0;
            players.values().forEach(p -> {
                p.state[0] = 100;
                p.state[1] = 0;
            });
        }

        private JsonNode payload() {
            ObjectNode root = JSON.createObjectNode();
            root.putObject("provider").put("name", "Counter-Strike 2").put("appid", 730).put("steamid", member);
            ObjectNode map = root.putObject("map");
            map.put("mode", "competitive").put("name", "de_dust2").put("phase", phase).put("round", round);
            map.putObject("team_ct").put("score", ctScore);
            map.putObject("team_t").put("score", tScore);
            ObjectNode wins = map.putObject("round_wins");
            roundWins.forEach(wins::put);
            ObjectNode roundNode = root.putObject("round");
            roundNode.put("phase", roundPhase);
            if (winTeam != null) {
                roundNode.put("win_team", winTeam);
            }
            if (bomb != null) {
                roundNode.put("bomb", bomb);
                root.putObject("bomb").put("player", bombPlayer);
            }
            Player self = players.get(member);
            ObjectNode player = root.putObject("player");
            player.put("steamid", member).put("name", self.name()).put("team", self.team());
            player.putObject("weapons").putObject("weapon_0").put("name", "weapon_ak47").put("state", "active");
            player.putObject("match_stats").put("kills", kills).put("deaths", deaths).put("assists", assists)
                    .put("mvps", mvps);
            player.putObject("state").put("health", self.state()[0]).put("round_kills", self.state()[1])
                    .put("round_killhs", roundKillHeadshots);
            ObjectNode all = root.putObject("allplayers");
            players.forEach((id, p) -> {
                ObjectNode node = all.putObject(id);
                node.put("name", p.name()).put("team", p.team());
                node.putObject("state").put("health", p.state()[0]).put("round_kills", p.state()[1]);
            });
            return root;
        }
    }

    // ------------------------------------------------------------------ Dota 2

    /** The state of a simulated Dota 2 match: a step changes it, then a payload is taken. */
    private static final class Dota2Script {

        private static final String IN_PROGRESS = "DOTA_GAMERULES_STATE_GAME_IN_PROGRESS";
        private static final String PRE_GAME = "DOTA_GAMERULES_STATE_PRE_GAME";
        private static final String TOWER_TOP = "dota_goodguys_tower1_top";
        private static final String TOWER_MID = "dota_goodguys_tower1_mid";

        private final String member;
        private String gameState = PRE_GAME;
        private int clock = -10;
        private String winTeam;
        private int kills;
        private int deaths;
        private int assists;
        private int killStreak;
        private int gold = 625;
        private int level = 1;
        private boolean alive = true;
        private int buybackCooldown;
        private final List<String> items = new ArrayList<>();
        private final List<ObjectNode> events = new ArrayList<>();
        private final List<String> radiantBuildings = new ArrayList<>(List.of(TOWER_TOP, TOWER_MID));

        private Dota2Script(String member) {
            this.member = member;
        }

        static List<JsonNode> build(String member) {
            Dota2Script sim = new Dota2Script(member);
            List<Consumer<Dota2Script>> steps = new ArrayList<>();
            // before the horn: a purchase
            steps.add(s -> { });
            steps.add(s -> { });
            steps.add(s -> {
                s.gold = 275;
                s.items.add("item_blink");
            });
            // the horn, then fights
            steps.add(s -> s.gameState = IN_PROGRESS);
            steps.add(s -> {
                s.kills = 1;
                s.killStreak = 1;
            });
            steps.add(s -> {
                s.kills = 3;
                s.killStreak = 3;
            });
            steps.add(s -> {
                s.assists++;
                s.level = 2;
            });
            // Roshan, the aegis, a tip
            steps.add(s -> s.event("roshan_killed", "killed_by_team", "radiant"));
            steps.add(s -> s.event("aegis_picked_up", "player_id", 0, "snatched", false));
            steps.add(s -> s.event("tip", "sender_player_id", 1, "receiver_player_id", 0, "tip_amount", 50));
            // a death, a tower falls, a buyback
            steps.add(s -> {
                s.deaths++;
                s.killStreak = 0;
                s.alive = false;
            });
            steps.add(s -> s.radiantBuildings.remove(TOWER_TOP));
            steps.add(s -> {
                s.alive = true;
                s.buybackCooldown = 480;
            });
            // the match ends
            steps.add(s -> s.winTeam = "radiant");

            List<JsonNode> payloads = new ArrayList<>();
            for (Consumer<Dota2Script> step : steps) {
                step.accept(sim);
                payloads.add(sim.payload());
                sim.clock += PERIOD_SECONDS;
            }
            return payloads;
        }

        private void event(String type, Object... fields) {
            ObjectNode event = JSON.createObjectNode();
            event.put("game_time", clock).put("event_type", type);
            for (int i = 0; i < fields.length; i += 2) {
                String key = (String) fields[i];
                Object value = fields[i + 1];
                switch (value) {
                    case Integer number -> event.put(key, number);
                    case Boolean flag -> event.put(key, flag);
                    default -> event.put(key, String.valueOf(value));
                }
            }
            events.add(event);
        }

        private JsonNode payload() {
            ObjectNode root = JSON.createObjectNode();
            root.putObject("provider").put("name", "Dota 2").put("appid", 570).put("steamid", member);
            ObjectNode map = root.putObject("map");
            map.put("matchid", "sim-dota-match").put("game_state", gameState).put("clock_time", clock);
            if (winTeam != null) {
                map.put("win_team", winTeam);
            }
            root.putObject("player").put("steamid", member).put("player_id", 0).put("team_name", "radiant")
                    .put("kills", kills).put("deaths", deaths).put("assists", assists)
                    .put("kill_streak", killStreak).put("gold", gold);
            root.putObject("hero").put("name", "npc_dota_hero_juggernaut").put("level", level)
                    .put("alive", alive).put("buyback_cooldown", buybackCooldown);
            ObjectNode itemNode = root.putObject("items");
            for (int i = 0; i < 6; i++) {
                itemNode.putObject("slot" + i).put("name", i < items.size() ? items.get(i) : "empty");
            }
            root.putArray("events").addAll(events);
            ObjectNode buildings = root.putObject("buildings");
            ObjectNode radiant = buildings.putObject("radiant");
            radiantBuildings.forEach(name -> radiant.putObject(name).put("health", 1800));
            buildings.putObject("dire").putObject("npc_dota_badguys_tower1_top").put("health", 1800);
            return root;
        }
    }
}
