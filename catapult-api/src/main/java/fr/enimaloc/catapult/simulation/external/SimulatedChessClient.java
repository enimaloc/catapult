package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.service.enrichment.chess.ChessClient;
import fr.enimaloc.catapult.service.enrichment.chess.ChessNotFoundException;
import fr.enimaloc.catapult.service.enrichment.chess.ChessRating;
import fr.enimaloc.catapult.service.enrichment.chess.ChessUnavailableException;
import fr.enimaloc.catapult.service.enrichment.chess.ChesscomDailyGame;
import fr.enimaloc.catapult.service.enrichment.chess.ChesscomFinishedGame;
import fr.enimaloc.catapult.service.enrichment.chess.ChesscomPlayer;
import fr.enimaloc.catapult.service.enrichment.chess.ChesscomStats;
import fr.enimaloc.catapult.service.enrichment.chess.LichessGame;
import fr.enimaloc.catapult.service.enrichment.chess.LichessUser;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Chess.com and Lichess in the mock profile: any name is a player (Chess.com lowercases it), except {@code gone},
 * which does not exist, and {@code down}, whose site is out of reach. Each player has two daily games on Chess.com
 * (one waiting for their move) and is playing a game on Lichess.
 * On each site a rated game ends every 10 minutes (see {@link SimulatedMatches}): a rapid one on Chess.com, a blitz
 * one on Lichess, whose ratings move with them (+8/-7 and +7/-6); the other ratings stay.
 */
@Primary
@Component
@ConditionalOnBooleanProperty(name = "catapult.simulation.enabled")
public class SimulatedChessClient implements ChessClient {

    private static final Instant WHEN = Instant.parse("2026-11-20T18:00:00Z");
    private static final int CHESSCOM_RAPID = 1_512;
    private static final int LICHESS_BLITZ = 1_720;

    private final SimulatedMatches matches;

    @Autowired
    public SimulatedChessClient() {
        this(Clock.systemUTC());
    }

    SimulatedChessClient(Clock clock) {
        this.matches = new SimulatedMatches(clock);
    }

    @Override
    public ChesscomPlayer chesscomPlayer(String username) {
        String name = known(username);
        return new ChesscomPlayer(Math.abs(name.hashCode()) + 1L, name, "https://www.chess.com/member/" + name, null,
                null);
    }

    @Override
    public ChesscomStats chesscomStats(String username) {
        known(username);
        return new ChesscomStats(Map.of(
                "rapid", new ChessRating(matches.rating(CHESSCOM_RAPID, 8, 7), 45, null, null, 1_600, 120, 60, 50, 10,
                        matches.played() == 0 ? WHEN : matches.endOf(matches.played())),
                "blitz", new ChessRating(1_430, 60, null, null, 1_480, 300, 150, 130, 20, WHEN),
                "daily", new ChessRating(1_650, 90, null, null, 1_700, 40, 25, 12, 3, WHEN)), null);
    }

    @Override
    public List<ChesscomDailyGame> chesscomGames(String username) {
        known(username);
        return List.of(
                new ChesscomDailyGame("https://www.chess.com/game/daily/1000000001", "white", "simulatedrival", true,
                        WHEN.plusSeconds(86_400), "chess"),
                new ChesscomDailyGame("https://www.chess.com/game/daily/1000000002", "black", "anotherrival", false,
                        WHEN.plusSeconds(43_200), "chess"));
    }

    @Override
    public LichessUser lichessUser(String username) {
        String name = known(username);
        return new LichessUser(name, username.strip(), null, "https://lichess.org/@/" + username.strip(), Map.of(
                "blitz", new ChessRating(matches.rating(LICHESS_BLITZ, 7, 6), 60, false, 12, null, 800, null, null, null,
                        null),
                "rapid", new ChessRating(1_810, 75, true, -5, null, 40, null, null, null, null)),
                840, 420, 380, 40, "https://lichess.org/SimGame1/white", WHEN);
    }

    /** The simulated rapid games that ended in {@code month}, oldest first. */
    @Override
    public List<ChesscomFinishedGame> chesscomArchive(String username, YearMonth month) {
        known(username);
        List<ChesscomFinishedGame> games = new ArrayList<>();
        for (int n = 1; n <= matches.played(); n++) {
            Instant end = matches.endOf(n);
            if (!YearMonth.from(end.atZone(ZoneOffset.UTC)).equals(month)) {
                continue;
            }
            boolean lost = matches.lostMatch(n);
            int lostSoFar = n / 3;
            games.add(new ChesscomFinishedGame("https://www.chess.com/game/live/" + (140_000_000_000L + n), end,
                    "rapid", n % 2 == 1 ? "white" : "black", "SimulatedRival", 1_540, lost ? "loss" : "win",
                    CHESSCOM_RAPID + (n - lostSoFar) * 8 - lostSoFar * 7, true));
        }
        return games;
    }

    /** The last {@code max} simulated blitz games, newest first. */
    @Override
    public List<LichessGame> lichessGames(String username, int max) {
        known(username);
        List<LichessGame> games = new ArrayList<>();
        for (int n = matches.played(); n >= 1 && games.size() < max; n--) {
            boolean lost = matches.lostMatch(n);
            String color = n % 2 == 1 ? "black" : "white";
            String other = "white".equals(color) ? "black" : "white";
            Instant end = matches.endOf(n);
            games.add(new LichessGame(String.format(Locale.ROOT, "Sim%05d", n), end.minusSeconds(300), end, "blitz",
                    color, "SimulatedRival", 1_760, lost ? other : color, lost ? -6 : 7));
        }
        return games;
    }

    private static String known(String username) {
        String name = username == null ? "" : username.strip().toLowerCase(Locale.ROOT);
        return switch (name) {
            case "gone" -> throw new ChessNotFoundException("no such player");
            case "down" -> throw new ChessUnavailableException("simulated outage");
            default -> name;
        };
    }
}
