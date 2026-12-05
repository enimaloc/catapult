package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStats;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStatsService;
import fr.enimaloc.catapult.service.enrichment.bungie.BungieStatsService;
import fr.enimaloc.catapult.service.enrichment.chess.ChessRating;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStats;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStatsService;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStats;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStatsService;
import fr.enimaloc.catapult.service.enrichment.hypixel.HypixelStatsService;
import fr.enimaloc.catapult.service.enrichment.osu.OsuStatsService;
import fr.enimaloc.catapult.service.enrichment.riot.RiotStats;
import fr.enimaloc.catapult.service.enrichment.riot.RiotStatsService;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Status;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellStatsService;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.Snapshot;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.Resolved;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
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
    private PublisherReaders readers;
    private UserAccount user;

    @BeforeEach
    void setUp() {
        readers = new PublisherReaders(blizzard, bungie, riot, faceit, chess, osu, hypixel, supercell,
                mock(fr.enimaloc.catapult.service.gameevents.PollerShare.class));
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

    private static ChessRating rating(int value) {
        return new ChessRating(value, null, null, null, null, null, null, null, null, null);
    }
}
