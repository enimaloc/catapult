package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.service.enrichment.chess.ChessNotFoundException;
import fr.enimaloc.catapult.service.enrichment.chess.ChessUnavailableException;
import fr.enimaloc.catapult.service.enrichment.chess.ChesscomDailyGame;
import fr.enimaloc.catapult.service.enrichment.chess.ChesscomFinishedGame;
import fr.enimaloc.catapult.service.enrichment.chess.LichessGame;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SimulatedChessClientTest {

    private final SimulatedChessClient client = new SimulatedChessClient();

    @Test
    void anyNameIsAPlayerAnswerExpectedShapes() {
        assertThat(client.chesscomPlayer("SimPlayer").username()).isEqualTo("simplayer");
        assertThat(client.chesscomPlayer("SimPlayer").playerId())
                .isEqualTo(client.chesscomPlayer("simplayer").playerId());
        assertThat(client.chesscomStats("sim").modes()).containsKeys("rapid", "blitz", "daily");
        assertThat(client.chesscomGames("sim")).hasSize(2).filteredOn(ChesscomDailyGame::yourTurn).hasSize(1);
        assertThat(client.lichessUser("SimPlayer").id()).isEqualTo("simplayer");
        assertThat(client.lichessUser("SimPlayer").username()).isEqualTo("SimPlayer");
        assertThat(client.lichessUser("SimPlayer").playingUrl()).isNotNull();
    }

    @Test
    void goneIsNotFoundAndDownIsAnOutage() {
        assertThatThrownBy(() -> client.chesscomPlayer("gone")).isInstanceOf(ChessNotFoundException.class);
        assertThatThrownBy(() -> client.lichessUser("Gone")).isInstanceOf(ChessNotFoundException.class);
        assertThatThrownBy(() -> client.chesscomStats("down")).isInstanceOf(ChessUnavailableException.class);
        assertThatThrownBy(() -> client.lichessUser("down")).isInstanceOf(ChessUnavailableException.class);
    }

    /** A clock the test moves forward. */
    private static final class MovingClock extends Clock {
        private Instant now = Instant.parse("2026-12-04T12:00:00Z");

        void advance(Duration by) {
            now = now.plus(by);
        }

        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test
    void aGameEndsEveryTenMinutesOnEachSite_withStableIdsAndTheRatingsTheyLeft() {
        MovingClock clock = new MovingClock();
        SimulatedChessClient chess = new SimulatedChessClient(clock);
        assertThat(chess.chesscomArchive("sim", YearMonth.of(2026, 12))).isEmpty();
        assertThat(chess.lichessGames("sim", 5)).isEmpty();

        clock.advance(Duration.ofMinutes(30));

        List<ChesscomFinishedGame> archive = chess.chesscomArchive("Sim", YearMonth.of(2026, 12));
        assertThat(archive).hasSize(3).extracting(ChesscomFinishedGame::result)
                .containsExactly("win", "win", "loss");
        assertThat(archive.getLast().endTime()).isEqualTo(Instant.parse("2026-12-04T12:30:00Z"));
        assertThat(archive.getLast().ratingAfter())
                .isEqualTo(chess.chesscomStats("sim").modes().get("rapid").rating());
        assertThat(archive).allMatch(game -> "rapid".equals(game.timeClass()) && game.rated());
        assertThat(chess.chesscomArchive("sim", YearMonth.of(2026, 11))).isEmpty();

        List<LichessGame> lichess = chess.lichessGames("sim", 5);
        assertThat(lichess).hasSize(3);
        // newest first, as Lichess exports them
        assertThat(lichess.getFirst().lastMoveAt()).isEqualTo(Instant.parse("2026-12-04T12:30:00Z"));
        assertThat(lichess.getFirst().winner()).isNotEqualTo(lichess.getFirst().color());
        assertThat(lichess).allMatch(game -> "blitz".equals(game.speed()));
        int blitz = chess.lichessUser("sim").perfs().get("blitz").rating();
        assertThat(lichess.stream().mapToInt(LichessGame::ratingDiff).sum()).isEqualTo(blitz - 1_720);

        clock.advance(Duration.ofMinutes(25));
        assertThat(chess.chesscomArchive("sim", YearMonth.of(2026, 12))).hasSize(5)
                .startsWith(archive.toArray(ChesscomFinishedGame[]::new));
        assertThat(chess.lichessGames("sim", 5)).hasSize(5).endsWith(lichess.toArray(LichessGame[]::new));
        assertThat(chess.lichessGames("sim", 2)).hasSize(2);
    }
}
