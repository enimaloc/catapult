package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.service.enrichment.chess.ChessUnavailableException;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStats;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStatsService;
import fr.enimaloc.catapult.service.enrichment.bungie.BungieStatsService;
import fr.enimaloc.catapult.service.enrichment.chess.ChessRating;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStats;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStatsService;
import fr.enimaloc.catapult.service.enrichment.chess.ChesscomFinishedGame;
import fr.enimaloc.catapult.service.enrichment.chess.LichessGame;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStats;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStatsService;
import fr.enimaloc.catapult.service.enrichment.hypixel.HypixelStatsService;
import fr.enimaloc.catapult.service.enrichment.osu.OsuStatsService;
import fr.enimaloc.catapult.service.enrichment.riot.RiotStats;
import fr.enimaloc.catapult.service.enrichment.riot.RiotStatsService;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Status;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellStatsService;
import fr.enimaloc.catapult.service.gameevents.Match;
import fr.enimaloc.catapult.service.gameevents.MatchSummaries;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.Snapshot;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.Resolved;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PublisherReadersTest {

    private final BlizzardStatsService blizzard = mock(BlizzardStatsService.class);
    private final BungieStatsService bungie = mock(BungieStatsService.class);
    private final RiotStatsService riot = mock(RiotStatsService.class);
    private final FaceitStatsService faceit = mock(FaceitStatsService.class);
    private final ChessStatsService chess = mock(ChessStatsService.class);
    private final OsuStatsService osu = mock(OsuStatsService.class);
    private final HypixelStatsService hypixel = mock(HypixelStatsService.class);
    private final SupercellStatsService supercell = mock(SupercellStatsService.class);
    private final DetectedGame game = new DetectedGame("x", GameBinding.SourceType.MANUAL, "Game");
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-05T20:00:00Z"));
    private final Clock clock = new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };
    private PublisherReaders readers;
    private UserAccount user;

    @BeforeEach
    void setUp() {
        readers = new PublisherReaders(blizzard, bungie, riot, faceit, chess, osu, hypixel, supercell,
                mock(fr.enimaloc.catapult.service.gameevents.PollerShare.class), clock);
        user = new UserAccount();
        user.setId(UUID.randomUUID());
    }

    private Snapshot read(ProviderKey provider) {
        StatsReader reader = readers.reader(provider);
        Resolved target = reader.resolve(user, game, "1").orElseThrow();
        ReadResult result = reader.read(user, target, Set.of(), false);
        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        return ((ReadResult.Ok) result).snapshot();
    }

    @Test
    void coversEveryPublisher() {
        assertThat(readers.all()).extracting(StatsReader::provider).containsExactlyInAnyOrder(ProviderKey.BLIZZARD,
                ProviderKey.BUNGIE, ProviderKey.RIOT, ProviderKey.FACEIT, ProviderKey.CHESS, ProviderKey.OSU,
                ProviderKey.HYPIXEL, ProviderKey.SUPERCELL);
    }

    @Test
    void aPublisherCoversOnlyTheGamesItKnows() {
        DetectedGame cs2 = new DetectedGame("730", GameBinding.SourceType.STEAM, "Counter-Strike 2");
        DetectedGame hades = new DetectedGame("1145360", GameBinding.SourceType.STEAM, "Hades");
        DetectedGame wow = new DetectedGame("WoW", GameBinding.SourceType.BATTLENET, "World of Warcraft");
        DetectedGame wowVariant = new DetectedGame("WoW:Forever", GameBinding.SourceType.BATTLENET, "WoW Forever");
        DetectedGame destiny = new DetectedGame("1085660", GameBinding.SourceType.STEAM, "Destiny 2");
        when(faceit.gameOf(cs2, "1905")).thenReturn(Optional.of(
                fr.enimaloc.catapult.service.enrichment.publisher.PublisherGames.FaceitGame.CS2));
        when(riot.gameOf("115")).thenReturn(Optional.of(
                fr.enimaloc.catapult.service.enrichment.publisher.PublisherGames.RiotGame.LOL));

        assertThat(covering(cs2, "1905")).containsExactly(ProviderKey.FACEIT);
        assertThat(covering(hades, "113112")).isEmpty();
        assertThat(covering(hades, null)).isEmpty();
        assertThat(covering(wow, null)).containsExactly(ProviderKey.BLIZZARD);
        assertThat(covering(wowVariant, null)).containsExactly(ProviderKey.BLIZZARD);
        assertThat(covering(destiny, "25657")).containsExactly(ProviderKey.BUNGIE);
        assertThat(covering(new DetectedGame("x", GameBinding.SourceType.MANUAL, "League of Legends"), "115"))
                .containsExactly(ProviderKey.RIOT);
        assertThat(covering(new DetectedGame("x", GameBinding.SourceType.MANUAL, "Chess"), null))
                .containsExactly(ProviderKey.CHESS);
    }

    private List<ProviderKey> covering(DetectedGame detected, String igdbId) {
        return readers.all().stream().filter(reader -> reader.covers(detected, igdbId))
                .map(StatsReader::provider).toList();
    }

    @Test
    void riotRankIsNonNumeric() {
        RiotStats stats = mock(RiotStats.class);
        RiotStats.LolStats lol = mock(RiotStats.LolStats.class);
        when(stats.status()).thenReturn(Status.OK);
        when(stats.lol()).thenReturn(lol);
        when(lol.ranked()).thenReturn(new RiotStats.Ranked(new RiotStats.Rank("GOLD", "II", 45, 10, 5), null));
        when(riot.forDetected(eq(user), eq("1"), any(), any())).thenReturn(Optional.of(stats));

        Snapshot snapshot = read(ProviderKey.RIOT);

        assertThat(snapshot.stats()).containsOnlyKeys("solo");
        assertThat(snapshot.stats().get("solo").number()).isNull();
        assertThat(snapshot.stats().get("solo").display()).isEqualTo("GOLD II · 45 LP");
    }

    @Test
    void faceitElo() {
        FaceitStats stats = mock(FaceitStats.class);
        FaceitStats.Cs2Stats cs2 = mock(FaceitStats.Cs2Stats.class);
        when(stats.status()).thenReturn(Status.OK);
        when(stats.cs2()).thenReturn(cs2);
        when(cs2.elo()).thenReturn(2010);
        when(cs2.skillLevel()).thenReturn(10);
        when(faceit.forDetected(eq(user), eq(game), eq("1"), any())).thenReturn(Optional.of(stats));

        Snapshot snapshot = read(ProviderKey.FACEIT);

        assertThat(snapshot.stats().get("elo").number()).isEqualByComparingTo("2010");
        assertThat(snapshot.stats().get("elo").name()).isEqualTo("Elo");
        assertThat(snapshot.stats().get("skillLevel").number()).isEqualByComparingTo("10");
    }

    @Test
    void chessKeysPerSite() {
        ChessStats stats = mock(ChessStats.class);
        ChessStats.Chesscom chesscom = mock(ChessStats.Chesscom.class);
        ChessStats.Lichess lichess = mock(ChessStats.Lichess.class);
        when(stats.status()).thenReturn(Status.OK);
        when(stats.chesscom()).thenReturn(chesscom);
        when(stats.lichess()).thenReturn(lichess);
        when(chesscom.ratings()).thenReturn(Map.of("blitz", rating(1500)));
        when(lichess.ratings()).thenReturn(Map.of("rapid", rating(1720)));
        when(chess.forDetected(eq(user), eq(game), eq("1"), any())).thenReturn(Optional.of(stats));

        Snapshot snapshot = read(ProviderKey.CHESS);

        assertThat(snapshot.stats()).containsOnlyKeys("chesscom.blitz", "lichess.rapid");
        assertThat(snapshot.stats().get("lichess.rapid").number()).isEqualByComparingTo("1720");
    }

    @Test
    void wowRecentAchievementsAreUnlocked() {
        BlizzardStats stats = mock(BlizzardStats.class);
        BlizzardStats.WowStats wow = mock(BlizzardStats.WowStats.class);
        when(stats.status()).thenReturn(Status.OK);
        when(stats.wow()).thenReturn(wow);
        when(wow.level()).thenReturn(80);
        when(wow.mythicRating()).thenReturn(2450.5);
        when(wow.recentAchievements()).thenReturn(List.of(new Achievement("6", "Gloire", "d", "i", true,
                Instant.EPOCH, null, 10, false)));
        when(blizzard.forDetected(eq(user), eq(game), eq("1"), any(), any())).thenReturn(Optional.of(stats));

        Snapshot snapshot = read(ProviderKey.BLIZZARD);

        assertThat(snapshot.unlocked()).containsOnlyKeys("6");
        assertThat(snapshot.stats().get("level").display()).isEqualTo("80");
        assertThat(snapshot.stats().get("mythicRating").display()).isEqualTo("2450.5");
    }

    @Test
    void absentIsNotResolvedAndUnavailableIsSkipped() {
        when(faceit.forDetected(eq(user), eq(game), eq("1"), any())).thenReturn(Optional.empty());
        assertThat(readers.reader(ProviderKey.FACEIT).resolve(user, game, "1")).isEmpty();

        FaceitStats down = mock(FaceitStats.class);
        when(down.status()).thenReturn(Status.UNAVAILABLE);
        when(faceit.forDetected(eq(user), eq(game), eq("1"), any())).thenReturn(Optional.of(down));
        assertThat(readers.reader(ProviderKey.FACEIT).read(user,
                new Resolved(ProviderKey.FACEIT, "1", game, "1"), Set.of(), false))
                .isInstanceOf(ReadResult.Skipped.class);
    }

    // --- chess games ---

    private static final Instant GAME_END = Instant.parse("2026-12-05T19:58:00Z");

    private static ChessStats chessStats(int rapid, Instant lastPlayed) {
        return new ChessStats(Status.OK, ChessStats.GAME, "Hikaru",
                new ChessStats.Chesscom(Status.OK, "hikaru", "https://www.chess.com/member/hikaru",
                        Map.of("rapid", new ChessRating(rapid, null, null, null, null, null, null, null, null,
                                lastPlayed)), null, null, null, null), null, null);
    }

    private static ChesscomFinishedGame chesscomGame(String url, Instant end, String result, int ratingAfter) {
        return new ChesscomFinishedGame(url, end, "rapid", "white", "Someone", 1498, result, ratingAfter, true);
    }

    /** One reading of the chess reader with the matches wanted. */
    private Snapshot readChess() {
        StatsReader reader = readers.reader(ProviderKey.CHESS);
        ReadResult result = reader.read(user, new Resolved(ProviderKey.CHESS, "1", game, "1"), Set.of(), true);
        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        return ((ReadResult.Ok) result).snapshot();
    }

    private void chesscomGames(List<ChesscomFinishedGame> games) {
        when(chess.chesscomArchive(eq(user), any())).thenReturn(Optional.of(games));
        when(chess.lichessGames(eq(user), anyInt())).thenReturn(Optional.empty());
    }

    @Test
    void chessProducesMatches() {
        assertThat(readers.reader(ProviderKey.CHESS).producesMatches()).isTrue();
    }

    @Test
    void chessDrawSummary() {
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, GAME_END.minusSeconds(3600))));
        chesscomGames(List.of(new ChesscomFinishedGame("https://www.chess.com/game/live/2", GAME_END, "blitz",
                "black", "MagnusFan", 1820, "draw", 1431, true)));

        Match match = readChess().matches().getFirst();

        assertThat(match.summary()).isEqualTo("Nulle contre MagnusFan (1 820)");
        assertThat(match.result()).isEqualTo("draw");
        assertThat(match.id()).isEqualTo("https://www.chess.com/game/live/2");
        assertThat(match.endedAt()).isEqualTo(GAME_END);
        assertThat(match.detail()).containsEntry("site", "chesscom").containsEntry("cadence", "blitz")
                .containsEntry("color", "black").containsEntry("opponent", "MagnusFan")
                .containsEntry("opponentRating", 1820).containsEntry("rating", 1431)
                .containsEntry("url", "https://www.chess.com/game/live/2");
    }

    @Test
    void previousMonthArchiveReadOnlyEarlyInTheMonth() {
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, null)));
        chesscomGames(List.of());

        now.set(Instant.parse("2026-12-01T05:59:59Z"));
        readChess();
        verify(chess).chesscomArchive(user, YearMonth.of(2026, 12));
        verify(chess).chesscomArchive(user, YearMonth.of(2026, 11));

        now.set(Instant.parse("2026-12-01T06:00:00Z"));
        readChess();
        verify(chess, times(2)).chesscomArchive(user, YearMonth.of(2026, 12));
        verify(chess, times(1)).chesscomArchive(user, YearMonth.of(2026, 11));
        verify(chess, times(2)).lichessGames(user, 5);
    }

    @Test
    void theChesscomGamesOfBothMonthsAreKept() {
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, null)));
        now.set(Instant.parse("2026-12-01T00:10:00Z"));
        when(chess.chesscomArchive(user, YearMonth.of(2026, 12))).thenReturn(Optional.of(List.of(
                chesscomGame("https://www.chess.com/game/live/12", Instant.parse("2026-12-01T00:05:00Z"), "win",
                        1508))));
        when(chess.chesscomArchive(user, YearMonth.of(2026, 11))).thenReturn(Optional.of(List.of(
                chesscomGame("https://www.chess.com/game/live/11", Instant.parse("2026-11-30T23:55:00Z"), "loss",
                        1500))));
        when(chess.lichessGames(eq(user), anyInt())).thenReturn(Optional.empty());

        assertThat(readChess().matches()).extracting(Match::id).containsExactlyInAnyOrder(
                "https://www.chess.com/game/live/12", "https://www.chess.com/game/live/11");
    }

    @Test
    void lichessGameCarriesItsRatingDiff() {
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, null)));
        when(chess.chesscomArchive(eq(user), any())).thenReturn(Optional.empty());
        when(chess.lichessGames(user, 5)).thenReturn(Optional.of(List.of(
                new LichessGame("q7ZvsdUF", GAME_END.minusSeconds(400), GAME_END, "blitz", "white", "MagnusFan",
                        1900, "white", 7),
                new LichessGame("Ab12Cd34", GAME_END.minusSeconds(4000), GAME_END.minusSeconds(3000), "rapid",
                        "black", "MagnusFan", 1820, "white", -6))));

        List<Match> matches = readChess().matches();

        Match won = matches.getFirst();
        assertThat(won.id()).isEqualTo("lichess:q7ZvsdUF");
        assertThat(won.result()).isEqualTo("win");
        assertThat(won.durationSeconds()).isEqualTo(400);
        assertThat(won.summary()).isEqualTo("Victoire contre MagnusFan (1 900) (+7)");
        assertThat(won.detail()).containsEntry("site", "lichess").containsEntry("ratingDelta", 7)
                .containsEntry("url", "https://lichess.org/q7ZvsdUF");
        assertThat(matches.get(1).summary()).isEqualTo("Défaite contre MagnusFan (1 820) (−6)");
        // the change comes with the game: nothing to read again
        assertThat(readers.reader(ProviderKey.CHESS).ratingDelta(user, new Resolved(ProviderKey.CHESS, "1"), won))
                .isEmpty();
    }

    @Test
    void chesscomRatingDeltaComparesWithThePreviousReading() {
        StatsReader reader = readers.reader(ProviderKey.CHESS);
        Instant before = GAME_END.minusSeconds(3600);
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, before)));
        chesscomGames(List.of());
        now.set(GAME_END.minusSeconds(60));
        readChess();
        // the stats cache moved on with the game: the previous reading still holds the rating before it
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1512, GAME_END)));
        chesscomGames(List.of(chesscomGame("https://www.chess.com/game/live/1", GAME_END, "win", 1512)));
        now.set(GAME_END.plusSeconds(60));
        Match match = readChess().matches().getFirst();

        Optional<Map<String, Object>> delta = reader.ratingDelta(user, new Resolved(ProviderKey.CHESS, "1"), match);

        assertThat(delta).contains(Map.of("ratingDelta", 12));
        assertThat(MatchSummaries.withSummary(ProviderKey.CHESS, match.withDetail(delta.orElseThrow())).summary())
                .isEqualTo("Victoire contre Someone (1 498) (+12)");
    }

    @Test
    void aStaleChesscomRatingFallsBackOnThePreviousGameOfTheArchive() {
        StatsReader reader = readers.reader(ProviderKey.CHESS);
        // the rating of the previous reading was last played before an earlier game: it does not count it
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, GAME_END.minusSeconds(3600))));
        chesscomGames(List.of(chesscomGame("https://www.chess.com/game/live/1", GAME_END.minusSeconds(600), "win",
                1508)));
        now.set(GAME_END.minusSeconds(60));
        readChess();
        chesscomGames(List.of(
                chesscomGame("https://www.chess.com/game/live/1", GAME_END.minusSeconds(600), "win", 1508),
                chesscomGame("https://www.chess.com/game/live/2", GAME_END, "win", 1515)));
        now.set(GAME_END.plusSeconds(60));
        Match match = readChess().matches().stream()
                .filter(m -> m.id().endsWith("/2")).findFirst().orElseThrow();

        // the rating after the earlier game of the same time class, not 1500
        assertThat(reader.ratingDelta(user, new Resolved(ProviderKey.CHESS, "1"), match))
                .contains(Map.of("ratingDelta", 7));
    }

    @Test
    void anUnratedChesscomGameHasNoRatingChange() {
        StatsReader reader = readers.reader(ProviderKey.CHESS);
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, GAME_END.minusSeconds(3600))));
        chesscomGames(List.of());
        now.set(GAME_END.minusSeconds(60));
        readChess();
        chesscomGames(List.of(new ChesscomFinishedGame("https://www.chess.com/game/live/1", GAME_END, "rapid",
                "white", "Someone", 1498, "win", 1512, false)));
        now.set(GAME_END.plusSeconds(60));
        Match match = readChess().matches().getFirst();

        assertThat(match.detail()).containsEntry("rated", false);
        assertThat(reader.ratingDelta(user, new Resolved(ProviderKey.CHESS, "1"), match)).isEmpty();
    }

    @Test
    void aChesscomRatingChangeAgainstTheResultIsDropped() {
        StatsReader reader = readers.reader(ProviderKey.CHESS);
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, GAME_END.minusSeconds(3600))));
        chesscomGames(List.of());
        now.set(GAME_END.minusSeconds(60));
        readChess();
        chesscomGames(List.of(chesscomGame("https://www.chess.com/game/live/1", GAME_END, "loss", 1510)));
        now.set(GAME_END.plusSeconds(60));
        Match match = readChess().matches().getFirst();

        assertThat(reader.ratingDelta(user, new Resolved(ProviderKey.CHESS, "1"), match)).isEmpty();
    }

    @Test
    void aChesscomRatingThatAlreadyCountsTheGameOrIsTooOldGivesNoDelta() {
        StatsReader reader = readers.reader(ProviderKey.CHESS);
        // the previous reading's rating already counts this game (last played at its end)
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1512, GAME_END)));
        chesscomGames(List.of());
        now.set(GAME_END.plusSeconds(10));
        readChess();
        chesscomGames(List.of(chesscomGame("https://www.chess.com/game/live/1", GAME_END, "win", 1520)));
        now.set(GAME_END.plusSeconds(60));
        Match match = readChess().matches().getFirst();
        assertThat(reader.ratingDelta(user, new Resolved(ProviderKey.CHESS, "1"), match)).isEmpty();

        // a previous reading more than 10 minutes old is not trusted
        UserAccount other = new UserAccount();
        other.setId(UUID.randomUUID());
        user = other;
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, GAME_END.minusSeconds(7200))));
        chesscomGames(List.of());
        now.set(GAME_END.minusSeconds(3600));
        readChess();
        chesscomGames(List.of(chesscomGame("https://www.chess.com/game/live/1", GAME_END, "win", 1512)));
        now.set(GAME_END.plusSeconds(60));
        Match late = readChess().matches().getFirst();
        assertThat(reader.ratingDelta(user, new Resolved(ProviderKey.CHESS, "1"), late)).isEmpty();
    }

    @Test
    void chessGamesAreNotReadWhenNotWanted() {
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, null)));

        StatsReader reader = readers.reader(ProviderKey.CHESS);
        ReadResult result = reader.read(user, new Resolved(ProviderKey.CHESS, "1", game, "1"), Set.of(), false);

        assertThat(((ReadResult.Ok) result).snapshot().matches()).isEmpty();
        verify(chess, never()).chesscomArchive(any(), any());
        verify(chess, never()).lichessGames(any(), anyInt());
    }

    @Test
    void aLichessRefusalAfterTheChesscomArchiveWasAskedIsNotALocalRefusal() {
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, null)));
        when(chess.chesscomArchive(eq(user), any())).thenReturn(Optional.of(List.of()));
        when(chess.lichessGames(eq(user), anyInt()))
                .thenThrow(new ChessUnavailableException.NotSent("the slot is taken"));

        ReadResult result = readers.reader(ProviderKey.CHESS).read(user,
                new Resolved(ProviderKey.CHESS, "1", game, "1"), Set.of(), true);

        // trying again would ask Chess.com again: it waits for the cadence
        assertThat(result).isInstanceOf(ReadResult.Skipped.class);
        assertThat(((ReadResult.Skipped) result).refusedLocally()).isFalse();
    }

    @Test
    void aChessRefusalBeforeAnyGameWasAskedIsALocalRefusal() {
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, null)));
        when(chess.chesscomArchive(eq(user), any()))
                .thenThrow(new ChessUnavailableException.NotSent("the slot is taken"));

        ReadResult result = readers.reader(ProviderKey.CHESS).read(user,
                new Resolved(ProviderKey.CHESS, "1", game, "1"), Set.of(), true);

        assertThat(((ReadResult.Skipped) result).refusedLocally()).isTrue();
    }

    @Test
    void aChessGamesFailureSkipsTheWholeReading() {
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, null)));
        when(chess.chesscomArchive(eq(user), any())).thenReturn(Optional.of(List.of()));
        when(chess.lichessGames(eq(user), anyInt()))
                .thenThrow(new fr.enimaloc.catapult.service.enrichment.chess.ChessUnavailableException("busy"));

        ReadResult result = readers.reader(ProviderKey.CHESS).read(user,
                new Resolved(ProviderKey.CHESS, "1", game, "1"), Set.of(), true);

        assertThat(result).isInstanceOf(ReadResult.Skipped.class);
    }

    private static ChessRating rating(int value) {
        return new ChessRating(value, null, null, null, null, null, null, null, null, null);
    }

    // --- the matches alone (a grace reading) ---

    @Test
    void readingTheMatchesAloneNeverReadsTheStats() {
        when(riot.matches(eq(user), eq("1"), any())).thenReturn(Optional.of(List.of(
                new fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LolMatch("EUW1_2", 420,
                        GAME_END.minusSeconds(1800), GAME_END, 1800, "Ahri", 8, 2, 11, 202, true))));

        ReadResult result = readers.reader(ProviderKey.RIOT).readMatches(user,
                new Resolved(ProviderKey.RIOT, "1", game, "1"));

        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        Snapshot snapshot = ((ReadResult.Ok) result).snapshot();
        assertThat(snapshot.matches()).extracting(Match::id).containsExactly("EUW1_2");
        assertThat(snapshot.stats()).isEmpty();
        verify(riot, never()).forDetected(any(), any(), any(), any());
    }

    @Test
    void aStatsFailureCannotHideTheMatchesReadAlone() {
        when(chess.forDetected(any(), any(), any(), any())).thenThrow(new ChessUnavailableException("down"));
        chesscomGames(List.of(chesscomGame("https://www.chess.com/game/live/1", GAME_END, "win", 1512)));

        ReadResult result = readers.reader(ProviderKey.CHESS).readMatches(user,
                new Resolved(ProviderKey.CHESS, "1", game, "1"));

        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        assertThat(((ReadResult.Ok) result).snapshot().matches()).extracting(Match::id)
                .containsExactly("https://www.chess.com/game/live/1");
        verify(chess, never()).forDetected(any(), any(), any(), any());
    }

    @Test
    void noMatchReadAloneSkipsTheReading() {
        when(riot.matches(eq(user), eq("1"), any())).thenReturn(Optional.empty());

        assertThat(readers.reader(ProviderKey.RIOT).readMatches(user, new Resolved(ProviderKey.RIOT, "1", game, "1")))
                .isInstanceOf(ReadResult.Skipped.class);
    }

    // --- what the chess reader keeps ---

    private Object chessReaderField(String name) throws ReflectiveOperationException {
        StatsReader reader = readers.reader(ProviderKey.CHESS);
        java.lang.reflect.Field field = reader.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(reader);
    }

    /** The earlier games the chess reader keeps for {@code member}, by game url. */
    private Map<?, ?> chessEarlier(UUID member) throws ReflectiveOperationException {
        Object memory = ((Map<?, ?>) chessReaderField("memory")).get(member);
        java.lang.reflect.Method earlier = memory.getClass().getDeclaredMethod("earlier");
        earlier.setAccessible(true);
        return (Map<?, ?>) earlier.invoke(memory);
    }

    @Test
    void theChessReaderKeepsTheEarlierGameOfTheKeptGamesOnly() throws ReflectiveOperationException {
        when(chess.forDetected(eq(user), eq(game), eq("1"), any()))
                .thenReturn(Optional.of(chessStats(1500, null)));
        List<ChesscomFinishedGame> month = new ArrayList<>();
        for (int i = 0; i < 30; i++) {
            month.add(chesscomGame("https://www.chess.com/game/live/" + i, GAME_END.minusSeconds(3600L * (30 - i)),
                    "win", 1500 + i));
        }
        chesscomGames(month);

        readChess();

        // the 20 latest games are kept (10 to 29), and only theirs
        assertThat(chessEarlier(user.getId()).keySet().stream().map(String::valueOf).toList())
                .containsExactlyInAnyOrderElementsOf(java.util.stream.IntStream.range(10, 30)
                        .mapToObj(i -> "https://www.chess.com/game/live/" + i).toList());
        // the oldest game kept still knows the game before it, which is not kept
        ChesscomFinishedGame oldest = month.get(10);
        Match match = new Match(oldest.url(), null, oldest.endTime(), "win", null, "summary",
                Map.of("site", "chesscom", "cadence", "rapid", "rating", 1510, "rated", true));
        assertThat(readers.reader(ProviderKey.CHESS).ratingDelta(user, new Resolved(ProviderKey.CHESS, "1"), match))
                .contains(Map.of("ratingDelta", 1));
    }

    @Test
    void theChessReaderRemembersABoundedNumberOfMembers() throws ReflectiveOperationException {
        when(chess.forDetected(any(), eq(game), eq("1"), any())).thenReturn(Optional.of(chessStats(1500, null)));
        when(chess.chesscomArchive(any(), any())).thenReturn(Optional.of(List.of()));
        when(chess.lichessGames(any(), anyInt())).thenReturn(Optional.empty());
        java.lang.reflect.Field kept = readers.reader(ProviderKey.CHESS).getClass().getDeclaredField("MEMBERS_KEPT");
        kept.setAccessible(true);
        int limit = kept.getInt(null);

        UserAccount first = user;
        for (int i = 0; i <= limit; i++) {
            readChess();
            user = new UserAccount();
            user.setId(UUID.randomUUID());
        }

        Map<?, ?> memory = (Map<?, ?>) chessReaderField("memory");
        assertThat(memory).hasSize(limit);
        // the member read the longest ago is the one forgotten
        assertThat(memory.containsKey(first.getId())).isFalse();
    }
}
