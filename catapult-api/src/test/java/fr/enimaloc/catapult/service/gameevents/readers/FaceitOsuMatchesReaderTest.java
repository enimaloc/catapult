package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.enrichment.GameEnrichmentCacheEntry;
import fr.enimaloc.catapult.domain.faceit.FaceitAccount;
import fr.enimaloc.catapult.domain.faceit.FaceitApiKeyEntry;
import fr.enimaloc.catapult.domain.osu.OsuAccount;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.getter.faceit.FaceitApiKeyRotator;
import fr.enimaloc.catapult.repository.enrichment.GameEnrichmentCacheRepository;
import fr.enimaloc.catapult.repository.faceit.FaceitAccountRepository;
import fr.enimaloc.catapult.repository.faceit.FaceitApiKeyRepository;
import fr.enimaloc.catapult.repository.osu.OsuAccountRepository;
import fr.enimaloc.catapult.service.enrichment.EnrichmentCache;
import fr.enimaloc.catapult.service.enrichment.EnrichmentProperties;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStatsService;
import fr.enimaloc.catapult.service.enrichment.bungie.BungieStatsService;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStatsService;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitClient;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitModels.GameProfile;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitModels.LastMatch;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitModels.Lifetime;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitModels.Player;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStatsService;
import fr.enimaloc.catapult.service.enrichment.hypixel.HypixelStatsService;
import fr.enimaloc.catapult.service.enrichment.osu.OsuClient;
import fr.enimaloc.catapult.service.enrichment.osu.OsuData;
import fr.enimaloc.catapult.service.enrichment.osu.OsuPlayerPacer;
import fr.enimaloc.catapult.service.enrichment.osu.OsuStatsService;
import fr.enimaloc.catapult.service.enrichment.osu.OsuTokenService;
import fr.enimaloc.catapult.service.enrichment.riot.RiotStatsService;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellStatsService;
import fr.enimaloc.catapult.service.gameevents.Match;
import fr.enimaloc.catapult.service.gameevents.MatchSummaries;
import fr.enimaloc.catapult.service.gameevents.PollerShare;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.Resolved;
import fr.enimaloc.catapult.service.osu.OsuCredentialsService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The FACEIT and osu! readers' finished matches, through the real stats services over mocked clients. */
class FaceitOsuMatchesReaderTest {

    private static final String PLAYER_ID = "player-1";
    private static final long OSU_ID = 7_562_902L;
    private static final Instant END = Instant.parse("2026-12-05T20:30:34Z");
    private static final String CS2_IGDB = "242408";
    private static final String OSU_IGDB = "3012";

    private final GameEnrichmentCacheRepository repository = mock(GameEnrichmentCacheRepository.class);
    private final Map<String, GameEnrichmentCacheEntry> store = new ConcurrentHashMap<>();
    private final FaceitClient faceitClient = mock(FaceitClient.class);
    private final FaceitApiKeyRepository faceitKeys = mock(FaceitApiKeyRepository.class);
    private final FaceitAccountRepository faceitAccounts = mock(FaceitAccountRepository.class);
    private final OsuClient osuClient = mock(OsuClient.class);
    private final OsuTokenService tokens = mock(OsuTokenService.class);
    private final OsuCredentialsService credentials = mock(OsuCredentialsService.class);
    private final OsuAccountRepository osuAccounts = mock(OsuAccountRepository.class);
    private final PollerShare share = mock(PollerShare.class);
    private final EnrichmentProperties properties = new EnrichmentProperties();
    private final DetectedGame cs2 = new DetectedGame("x", GameBinding.SourceType.MANUAL, "Counter-Strike 2");
    private final DetectedGame osuGame = new DetectedGame("y", GameBinding.SourceType.MANUAL, "osu!");
    private final AtomicReference<Instant> now = new AtomicReference<>(END.plusSeconds(60));
    private final Clock clock = new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };
    private PublisherReaders readers;
    private UserAccount user;

    @BeforeEach
    void setUp() {
        when(repository.findBySourceAndLookupKey(anyString(), anyString())).thenAnswer(inv ->
                Optional.ofNullable(store.get(inv.getArgument(0) + "|" + inv.getArgument(1))));
        when(repository.save(any(GameEnrichmentCacheEntry.class))).thenAnswer(inv -> {
            GameEnrichmentCacheEntry e = inv.getArgument(0);
            store.put(e.getSource() + "|" + e.getLookupKey(), e);
            return e;
        });
        EnrichmentCache cache = new EnrichmentCache(repository, properties, JsonMapper.builder().build());
        when(faceitKeys.findByExclusiveFalse()).thenReturn(List.of(new FaceitApiKeyEntry("k")));
        FaceitStatsService faceit = new FaceitStatsService(cache, faceitClient,
                new FaceitApiKeyRotator(faceitKeys, new SimpleMeterRegistry()), faceitAccounts, properties);
        OsuStatsService osu = new OsuStatsService(cache, osuClient, tokens, credentials, osuAccounts, properties,
                new OsuPlayerPacer());
        readers = new PublisherReaders(mock(BlizzardStatsService.class), mock(BungieStatsService.class),
                mock(RiotStatsService.class), faceit, mock(ChessStatsService.class), osu,
                mock(HypixelStatsService.class), mock(SupercellStatsService.class), share, clock);

        user = new UserAccount();
        user.setId(UUID.randomUUID());
        when(share.tryAcquire(any())).thenReturn(true);

        FaceitAccount faceitRow = new FaceitAccount(user.getId());
        faceitRow.setNickname("Catapult");
        faceitRow.setPlayerId(PLAYER_ID);
        when(faceitAccounts.findById(user.getId())).thenReturn(Optional.of(faceitRow));
        when(faceitClient.player(PLAYER_ID)).thenReturn(player(1850));
        when(faceitClient.lifetime(PLAYER_ID, "cs2")).thenReturn(
                new Lifetime(420, 231, 55, 1.12, 48, 2, 9, List.of(true, false)));
        when(faceitClient.lastMatch(PLAYER_ID, "cs2")).thenReturn(Optional.empty());
        when(faceitClient.lastMatchNow(PLAYER_ID, "cs2")).thenReturn(Optional.of(
                new LastMatch("1-m2", "de_mirage", "13 / 11", false, 14, 19, 0.74, END)));

        when(credentials.available()).thenReturn(true);
        OsuAccount osuRow = new OsuAccount(user.getId());
        osuRow.setOsuUserId(OSU_ID);
        osuRow.setUsername("Inspector");
        osuRow.setPlaymode("osu");
        osuRow.setRefreshTokenEnc("enc");
        when(osuAccounts.findById(user.getId())).thenReturn(Optional.of(osuRow));
        when(tokens.accessToken(user.getId())).thenReturn(Optional.of("token"));
        OsuData.Statistics statistics = new OsuData.Statistics(4321.5, 12_345, 678, 98.7, 23_456L, 1_234_567L, 101,
                42.0, 1_234, 9_876_543_210L, true);
        when(osuClient.me("token")).thenReturn(new OsuData.Me(OSU_ID, "Inspector", "osu", "FR", statistics,
                Map.of("osu", statistics)));
        when(osuClient.recentScores(anyLong(), anyString(), anyInt(), anyString())).thenReturn(List.of());
    }

    private static Player player(int elo) {
        return new Player(PLAYER_ID, "Catapult", null, "fr", null, new GameProfile(8, elo, "EU"));
    }

    private static OsuData.Score score(long id, String rank, Double pp, double accuracy, boolean passed) {
        return new OsuData.Score(id, "osu", rank, pp, accuracy, 1_337, List.of("HD", "DT"), passed, END,
                new OsuData.Beatmap(129_891L, "Freedom Dive", "xi", "FOUR DIMENSIONS", 7.8,
                        "https://osu.ppy.sh/b/129891"));
    }

    private StatsReader reader(ProviderKey provider) {
        return readers.reader(provider);
    }

    private Resolved target(ProviderKey provider) {
        return provider == ProviderKey.FACEIT ? reader(provider).resolve(user, cs2, CS2_IGDB).orElseThrow()
                : reader(provider).resolve(user, osuGame, OSU_IGDB).orElseThrow();
    }

    private List<Match> matches(ProviderKey provider) {
        ReadResult result = reader(provider).read(user, target(provider), Set.of(), true);
        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        return ((ReadResult.Ok) result).snapshot().matches();
    }

    @Test
    void faceitAndOsuProduceMatches() {
        assertThat(reader(ProviderKey.FACEIT).producesMatches()).isTrue();
        assertThat(reader(ProviderKey.OSU).producesMatches()).isTrue();
    }

    @Test
    void faceitLastMatchBecomesAMatchWithEloDelta() {
        List<Match> found = matches(ProviderKey.FACEIT);

        assertThat(found).hasSize(1);
        Match match = found.getFirst();
        assertThat(match.id()).isEqualTo("1-m2");
        assertThat(match.endedAt()).isEqualTo(END);
        assertThat(match.result()).isEqualTo("loss");
        assertThat(match.detail()).containsEntry("map", "Mirage").containsEntry("score", "11-13")
                .containsEntry("kills", 14).containsEntry("deaths", 19).containsEntry("kd", "14/19")
                .containsEntry("kdRatio", 0.74);
        assertThat(match.summary()).isEqualTo("Défaite 11-13 sur Mirage");

        // The Elo read again now, against the cached one (1 850)
        when(faceitClient.playerNow(PLAYER_ID)).thenReturn(player(1832));
        Optional<Map<String, Object>> delta = reader(ProviderKey.FACEIT).ratingDelta(user, target(ProviderKey.FACEIT),
                match);

        assertThat(delta).contains(Map.of("eloDelta", -18));
        assertThat(MatchSummaries.withSummary(ProviderKey.FACEIT, match.withDetail(delta.get())).summary())
                .isEqualTo("Défaite 11-13 sur Mirage (−18 Elo)");
        // the cached Elo was the reference (one cached read), the player was read again without waiting
        verify(faceitClient, times(1)).player(PLAYER_ID);
        verify(faceitClient).playerNow(PLAYER_ID);
    }

    @Test
    void aFaceitWinIsScoredWithItsTeamFirst() {
        when(faceitClient.lastMatchNow(PLAYER_ID, "cs2")).thenReturn(Optional.of(
                new LastMatch("1-m3", "de_dust2", "9 / 13", true, 21, 15, 1.4, END)));

        Match match = matches(ProviderKey.FACEIT).getFirst();

        assertThat(match.result()).isEqualTo("win");
        assertThat(match.summary()).isEqualTo("Victoire 13-9 sur Dust2");
    }

    @Test
    void aFaceitEloChangeAgainstTheResultIsDropped() {
        Match lost = matches(ProviderKey.FACEIT).getFirst();
        when(faceitClient.playerNow(PLAYER_ID)).thenReturn(player(1875));

        assertThat(reader(ProviderKey.FACEIT).ratingDelta(user, target(ProviderKey.FACEIT), lost)).isEmpty();
    }

    @Test
    void theFaceitEloReadAgainIsTheNextMatchReference() {
        Match lost = matches(ProviderKey.FACEIT).getFirst();
        Resolved target = target(ProviderKey.FACEIT);
        when(faceitClient.playerNow(PLAYER_ID)).thenReturn(player(1832));
        reader(ProviderKey.FACEIT).ratingDelta(user, target, lost);

        // the cache still says 1 850: the Elo read again (1 832) is the reference within 10 minutes
        now.set(now.get().plusSeconds(300));
        when(faceitClient.playerNow(PLAYER_ID)).thenReturn(player(1810));
        assertThat(reader(ProviderKey.FACEIT).ratingDelta(user, target, lost)).contains(Map.of("eloDelta", -22));

        // beyond it, the cached Elo is the reference again
        now.set(now.get().plusSeconds(900));
        when(faceitClient.playerNow(PLAYER_ID)).thenReturn(player(1800));
        assertThat(reader(ProviderKey.FACEIT).ratingDelta(user, target, lost)).contains(Map.of("eloDelta", -50));
    }

    @Test
    void faceitMatchesAreNotReadWhenNotWanted() {
        ReadResult result = reader(ProviderKey.FACEIT).read(user, target(ProviderKey.FACEIT), Set.of(), false);

        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        assertThat(((ReadResult.Ok) result).snapshot().matches()).isEmpty();
        verify(faceitClient, never()).lastMatchNow(anyString(), anyString());
    }

    @Test
    void theFaceitShareSpentSkipsTheReading() {
        Resolved target = target(ProviderKey.FACEIT);
        when(share.tryAcquire(PollerShare.Pool.FACEIT)).thenReturn(false);

        ReadResult result = reader(ProviderKey.FACEIT).read(user, target, Set.of(), true);
        assertThat(result).isInstanceOf(ReadResult.Skipped.class);
        // nothing was sent: the poller reads it again at its next tick
        assertThat(((ReadResult.Skipped) result).refusedLocally()).isTrue();
        verify(faceitClient, never()).lastMatchNow(anyString(), anyString());
    }

    @Test
    void anOsuStatsRefusalAfterThePlaysWereAskedIsNotALocalRefusal() {
        // not resolved first: nothing cached nor paced, the stats are asked after the plays
        Resolved target = new Resolved(ProviderKey.OSU, OSU_IGDB, osuGame, OSU_IGDB);
        when(osuClient.recentPlays(OSU_ID, "osu", 5, "token")).thenReturn(List.of());
        when(osuClient.me("token")).thenThrow(new fr.enimaloc.catapult.service.enrichment.osu.OsuExceptions.NotSent());

        ReadResult result = reader(ProviderKey.OSU).read(user, target, Set.of(), true);

        assertThat(result).isInstanceOf(ReadResult.Skipped.class);
        assertThat(((ReadResult.Skipped) result).refusedLocally()).isFalse();
    }

    @Test
    void osuPassedScoreSummary() {
        when(osuClient.recentPlays(OSU_ID, "osu", 5, "token")).thenReturn(List.of(
                score(4_200_000_001L, "S", 412.3, 98.72, true)));

        Match match = matches(ProviderKey.OSU).getFirst();

        assertThat(match.id()).isEqualTo("4200000001");
        assertThat(match.endedAt()).isEqualTo(END);
        assertThat(match.result()).isEqualTo("win");
        assertThat(match.summary()).isEqualTo("S sur Freedom Dive [FOUR DIMENSIONS] — 412 pp, 98,7 %");
        assertThat(match.detail()).containsEntry("title", "Freedom Dive").containsEntry("artist", "xi")
                .containsEntry("version", "FOUR DIMENSIONS").containsEntry("stars", 7.8).containsEntry("rank", "S")
                .containsEntry("pp", 412.3).containsEntry("accuracy", 98.72).containsEntry("combo", 1_337)
                .containsEntry("mods", "HD,DT").containsEntry("passed", true);
    }

    @Test
    void osuFailedScoreIsAMatchWithoutResult() {
        when(osuClient.recentPlays(OSU_ID, "osu", 5, "token")).thenReturn(List.of(
                score(4_200_000_002L, "F", null, 87.31, false), score(4_200_000_001L, "S", 412.3, 98.72, true)));

        List<Match> found = matches(ProviderKey.OSU);

        assertThat(found).extracting(Match::id).containsExactly("4200000002", "4200000001");
        Match failed = found.getFirst();
        assertThat(failed.result()).isNull();
        assertThat(failed.detail()).containsEntry("passed", false).doesNotContainKey("pp");
        assertThat(failed.summary()).isEqualTo("Échec sur Freedom Dive [FOUR DIMENSIONS] — 87,3 %");
    }

    @Test
    void osuPlaysAreNotReadWhenNotWanted() {
        ReadResult result = reader(ProviderKey.OSU).read(user, target(ProviderKey.OSU), Set.of(), false);

        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        verify(osuClient, never()).recentPlays(anyLong(), anyString(), anyInt(), anyString());
    }

    @Test
    void theOsuShareSpentSkipsTheReading() {
        Resolved target = target(ProviderKey.OSU);
        when(share.tryAcquire(PollerShare.Pool.OSU)).thenReturn(false);

        assertThat(reader(ProviderKey.OSU).read(user, target, Set.of(), true)).isInstanceOf(ReadResult.Skipped.class);
        verify(osuClient, never()).recentPlays(anyLong(), anyString(), anyInt(), anyString());
    }
}
