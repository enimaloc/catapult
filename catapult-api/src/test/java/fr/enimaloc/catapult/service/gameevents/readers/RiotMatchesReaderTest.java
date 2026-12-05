package fr.enimaloc.catapult.service.gameevents.readers;

import fr.enimaloc.catapult.service.enrichment.riot.RiotUnavailableException;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.enrichment.GameEnrichmentCacheEntry;
import fr.enimaloc.catapult.domain.riot.RiotAccount;
import fr.enimaloc.catapult.domain.riot.RiotApiKeyEntry;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.getter.riot.RiotApiKeyRotator;
import fr.enimaloc.catapult.repository.enrichment.GameEnrichmentCacheRepository;
import fr.enimaloc.catapult.repository.riot.RiotAccountRepository;
import fr.enimaloc.catapult.repository.riot.RiotApiKeyRepository;
import fr.enimaloc.catapult.service.enrichment.EnrichmentCache;
import fr.enimaloc.catapult.service.enrichment.EnrichmentProperties;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStatsService;
import fr.enimaloc.catapult.service.enrichment.bungie.BungieStatsService;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStatsService;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStatsService;
import fr.enimaloc.catapult.service.enrichment.hypixel.HypixelStatsService;
import fr.enimaloc.catapult.service.enrichment.osu.OsuStatsService;
import fr.enimaloc.catapult.service.enrichment.riot.RiotClient;
import fr.enimaloc.catapult.service.enrichment.riot.RiotGameDataService;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.Champion;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.Champions;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LeagueEntry;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LolMatch;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.LolSummoner;
import fr.enimaloc.catapult.service.enrichment.riot.RiotModels.TftMatch;
import fr.enimaloc.catapult.service.enrichment.riot.RiotPlatform;
import fr.enimaloc.catapult.service.enrichment.riot.RiotPlatform.Cluster;
import fr.enimaloc.catapult.service.enrichment.riot.RiotStatsService;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellStatsService;
import fr.enimaloc.catapult.service.gameevents.Match;
import fr.enimaloc.catapult.service.gameevents.MatchSummaries;
import fr.enimaloc.catapult.service.gameevents.PollerShare;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.Resolved;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** The Riot reader's finished matches, through the real stats service over a mocked client. */
class RiotMatchesReaderTest {

    private static final String PUUID = "puuid-1";
    private static final String KEY_ID = fr.enimaloc.catapult.service.ApiKeyHasher.id("RGAPI-k");
    private static final Instant END = Instant.parse("2026-12-05T20:30:34Z");

    private final GameEnrichmentCacheRepository repository = mock(GameEnrichmentCacheRepository.class);
    private final Map<String, GameEnrichmentCacheEntry> store = new ConcurrentHashMap<>();
    private final RiotClient client = mock(RiotClient.class);
    private final RiotApiKeyRepository keyRepository = mock(RiotApiKeyRepository.class);
    private final RiotAccountRepository accounts = mock(RiotAccountRepository.class);
    private final PollerShare share = mock(PollerShare.class);
    private final EnrichmentProperties properties = new EnrichmentProperties();
    private final DetectedGame lol = new DetectedGame("x", GameBinding.SourceType.MANUAL, "League of Legends");
    private final java.util.concurrent.atomic.AtomicReference<Instant> now =
            new java.util.concurrent.atomic.AtomicReference<>(END.plusSeconds(60));
    private final java.time.Clock clock = new java.time.Clock() {
        @Override public java.time.ZoneId getZone() { return java.time.ZoneOffset.UTC; }
        @Override public java.time.Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };
    private StatsReader reader;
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
        when(keyRepository.findByExclusiveFalse()).thenReturn(List.of(new RiotApiKeyEntry("RGAPI-k", null)));
        RiotApiKeyRotator keys = new RiotApiKeyRotator(keyRepository, new SimpleMeterRegistry());
        EnrichmentCache cache = new EnrichmentCache(repository, properties, JsonMapper.builder().build());
        RiotGameDataService gameData = new RiotGameDataService(cache, client, keys, properties);
        RiotStatsService riot = new RiotStatsService(cache, client, keys, accounts,
                mock(fr.enimaloc.catapult.service.riot.RiotAccountService.class), gameData, properties);
        properties.getRiot().setTftIgdbId("1234");
        reader = new PublisherReaders(mock(BlizzardStatsService.class), mock(BungieStatsService.class), riot,
                mock(FaceitStatsService.class), mock(ChessStatsService.class), mock(OsuStatsService.class),
                mock(HypixelStatsService.class), mock(SupercellStatsService.class), share, clock)
                .reader(ProviderKey.RIOT);

        user = new UserAccount();
        user.setId(UUID.randomUUID());
        RiotAccount row = new RiotAccount(user.getId());
        row.setGameName("Catapult");
        row.setTagLine("EUW");
        row.setPuuid(PUUID);
        row.setPuuidKeyId(KEY_ID);
        row.setPlatform("euw1");
        row.setRegion("europe");
        when(accounts.findById(user.getId())).thenReturn(Optional.of(row));
        when(share.tryAcquire(PollerShare.Pool.RIOT)).thenReturn(true);
        when(client.lolSummoner(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(new LolSummoner(312, 6));
        when(client.lolLeague(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "II", 57, 61, 54)));
        when(client.lolActiveGame(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(Optional.empty());
        when(client.tftLeague(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_TFT", "PLATINUM", "IV", 3, 22, 71)));
        when(client.latestVersion()).thenReturn("16.23.1");
        when(client.champions("16.23.1", "fr_FR")).thenReturn(new Champions("16.23.1", Map.of(
                "103", new Champion("Ahri", "Ahri"), "62", new Champion("MonkeyKing", "Wukong"))));
        when(client.lolMatchIds(Cluster.EUROPE, PUUID, 5, KEY_ID)).thenReturn(List.of("EUW1_2"));
        when(client.lolMatch(Cluster.EUROPE, "EUW1_2", PUUID, KEY_ID)).thenReturn(Optional.of(ahri(420)));
    }

    private static LolMatch ahri(int queueId) {
        return new LolMatch("EUW1_2", queueId, END.minusSeconds(1834), END, 1834, "Ahri", 8, 2, 11, 202, true);
    }

    private ReadResult readOnce(String igdbId) {
        Resolved target = reader.resolve(user, lol, igdbId).orElseThrow();
        return reader.read(user, target, Set.of(), true);
    }

    private List<Match> matches(String igdbId) {
        ReadResult result = readOnce(igdbId);
        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        return ((ReadResult.Ok) result).snapshot().matches();
    }

    @Test
    void theRiotReaderProducesMatches() {
        assertThat(reader.producesMatches()).isTrue();
    }

    @Test
    void newLolMatchCarriesChampionKdaAndCs() {
        List<Match> matches = matches("115");

        assertThat(matches).hasSize(1);
        Match match = matches.getFirst();
        assertThat(match.id()).isEqualTo("EUW1_2");
        assertThat(match.result()).isEqualTo("win");
        assertThat(match.endedAt()).isEqualTo(END);
        assertThat(match.startedAt()).isEqualTo(END.minusSeconds(1834));
        assertThat(match.durationSeconds()).isEqualTo(1834);
        assertThat(match.detail()).containsEntry("queue", "solo").containsEntry("champion", "Ahri")
                .containsEntry("kills", 8).containsEntry("deaths", 2).containsEntry("assists", 11)
                .containsEntry("kda", "8/2/11").containsEntry("cs", 202);
        assertThat(match.summary()).isEqualTo("Victoire — Ahri 8/2/11");
    }

    @Test
    void theChampionIsNamedAsDataDragonNamesItInFrench() {
        when(client.lolMatch(Cluster.EUROPE, "EUW1_2", PUUID, KEY_ID)).thenReturn(Optional.of(new LolMatch(
                "EUW1_2", 450, null, END, 1200, "MonkeyKing", 1, 9, 4, 30, false)));

        Match match = matches("115").getFirst();

        assertThat(match.detail()).containsEntry("champion", "Wukong").containsEntry("queue", "aram");
        assertThat(match.result()).isEqualTo("loss");
        assertThat(match.startedAt()).isEqualTo(END.minusSeconds(1200));
        assertThat(match.summary()).isEqualTo("Défaite — Wukong 1/9/4");
    }

    @Test
    void detailOnlyFetchedForANewId() {
        matches("115");
        when(client.lolMatchIds(Cluster.EUROPE, PUUID, 5, KEY_ID)).thenReturn(List.of("EUW1_2"));
        List<Match> again = matches("115");

        assertThat(again).extracting(Match::id).containsExactly("EUW1_2");
        verify(client, times(2)).lolMatchIds(Cluster.EUROPE, PUUID, 5, KEY_ID);
        verify(client, times(1)).lolMatch(Cluster.EUROPE, "EUW1_2", PUUID, KEY_ID);
    }

    @Test
    void aRefusalAfterTheMatchIdsWereAskedIsNotALocalRefusal() {
        Resolved target = reader.resolve(user, lol, "115").orElseThrow();
        when(client.lolMatch(Cluster.EUROPE, "EUW1_2", PUUID, KEY_ID))
                .thenThrow(new RiotUnavailableException.NotSent("no slot now"));

        ReadResult result = reader.read(user, target, Set.of(), true);

        assertThat(result).isInstanceOf(ReadResult.Skipped.class);
        assertThat(((ReadResult.Skipped) result).refusedLocally()).isFalse();
    }

    @Test
    void riotShareSpentSkipsTheReadingWithoutError() {
        Resolved target = reader.resolve(user, lol, "115").orElseThrow();
        when(share.tryAcquire(PollerShare.Pool.RIOT)).thenReturn(false);

        ReadResult result = reader.read(user, target, Set.of(), true);

        assertThat(result).isInstanceOf(ReadResult.Skipped.class);
        verify(client, never()).lolMatchIds(any(), anyString(), anyInt(), anyString());
    }

    @Test
    void theSummaryCarriesTheLpReadAgainRightNow() {
        Match match = matches("115").getFirst();
        when(client.lolLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "II", 78, 62, 54)));

        Map<String, Object> delta = reader.ratingDelta(user, reader.resolve(user, lol, "115").orElseThrow(), match)
                .orElseThrow();

        assertThat(delta).containsExactly(Map.entry("lpDelta", 21));
        assertThat(MatchSummaries.withSummary(ProviderKey.RIOT, match.withDetail(delta)).summary())
                .isEqualTo("Victoire — Ahri 8/2/11 (+21 LP)");
    }

    @Test
    void aLossAcrossADivisionIsNegative() {
        when(client.lolMatch(Cluster.EUROPE, "EUW1_2", PUUID, KEY_ID)).thenReturn(Optional.of(new LolMatch(
                "EUW1_2", 420, null, END, 1600, "Ahri", 2, 7, 3, 150, false)));
        Match match = matches("115").getFirst();
        when(client.lolLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "III", 82, 61, 55)));

        Map<String, Object> delta = reader.ratingDelta(user, reader.resolve(user, lol, "115").orElseThrow(), match)
                .orElseThrow();

        assertThat(delta).containsEntry("lpDelta", -75);
        assertThat(MatchSummaries.withSummary(ProviderKey.RIOT, match.withDetail(delta)).summary())
                .isEqualTo("Défaite — Ahri 2/7/3 (−75 LP)");
    }

    @Test
    void anUnrankedQueueHasNoLpChange() {
        when(client.lolMatch(Cluster.EUROPE, "EUW1_2", PUUID, KEY_ID)).thenReturn(Optional.of(ahri(450)));
        Match match = matches("115").getFirst();

        assertThat(reader.ratingDelta(user, reader.resolve(user, lol, "115").orElseThrow(), match)).isEmpty();
        verify(client, times(1)).lolLeague(RiotPlatform.EUW1, PUUID, KEY_ID);
    }

    @Test
    void anUnchangedRankHasNoLpChange() {
        Match match = matches("115").getFirst();
        when(client.lolLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "II", 57, 61, 54)));

        assertThat(reader.ratingDelta(user, reader.resolve(user, lol, "115").orElseThrow(), match)).isEmpty();
    }

    @Test
    void aTftTopFourIsAWinWithItsPlacement() {
        when(client.tftMatchIds(Cluster.EUROPE, PUUID, 5, KEY_ID)).thenReturn(List.of("EUW1_9", "EUW1_8"));
        when(client.tftMatch(Cluster.EUROPE, "EUW1_9", PUUID, KEY_ID)).thenReturn(Optional.of(
                new TftMatch("EUW1_9", 1100, END.minusSeconds(4000), 2000, 3)));
        when(client.tftMatch(Cluster.EUROPE, "EUW1_8", PUUID, KEY_ID)).thenReturn(Optional.of(
                new TftMatch("EUW1_8", 1100, END.minusSeconds(9000), 2000, 6)));

        List<Match> matches = matches("1234");

        assertThat(matches).extracting(Match::id).containsExactly("EUW1_9", "EUW1_8");
        Match top3 = matches.getFirst();
        assertThat(top3.result()).isEqualTo("win");
        assertThat(top3.endedAt()).isEqualTo(END.minusSeconds(2000));
        assertThat(top3.detail()).containsEntry("placement", 3).containsEntry("queue", "tft-ranked");
        assertThat(top3.summary()).isEqualTo("Top 3 — TFT");
        assertThat(matches.get(1).result()).isEqualTo("loss");
        assertThat(matches.get(1).summary()).isEqualTo("6e — TFT");

        when(client.tftLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_TFT", "PLATINUM", "IV", 38, 23, 71)));
        Map<String, Object> delta = reader.ratingDelta(user, reader.resolve(user, lol, "1234").orElseThrow(), top3)
                .orElseThrow();
        assertThat(MatchSummaries.withSummary(ProviderKey.RIOT, top3.withDetail(delta)).summary())
                .isEqualTo("Top 3 — TFT (+35 LP)");
    }

    private Resolved resolved(String igdbId) {
        return reader.resolve(user, lol, igdbId).orElseThrow();
    }

    @Test
    void theLpReReadNeverWaitsForTheLimiter() {
        Match match = matches("115").getFirst();
        when(client.lolLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "II", 78, 62, 54)));

        reader.ratingDelta(user, resolved("115"), match);

        verify(client, times(1)).lolLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID);
        // the only waiting league read is the cached one of the first reading
        verify(client, times(1)).lolLeague(RiotPlatform.EUW1, PUUID, KEY_ID);
    }

    @Test
    void aStatsOnlyReadingNeverCallsTheMatchRoutes() {
        when(share.tryAcquire(PollerShare.Pool.RIOT)).thenReturn(false);

        ReadResult result = reader.read(user, resolved("115"), Set.of(), false);

        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        assertThat(((ReadResult.Ok) result).snapshot().stats()).containsKey("solo");
        assertThat(((ReadResult.Ok) result).snapshot().matches()).isEmpty();
        verify(client, never()).lolMatchIds(any(), anyString(), anyInt(), anyString());
    }

    @Test
    void aMatchFailureWithMatchesWantedSkipsTheWholeReading() {
        when(client.lolMatchIds(Cluster.EUROPE, PUUID, 5, KEY_ID))
                .thenThrow(new fr.enimaloc.catapult.service.enrichment.riot.RiotForbiddenException("forbidden"));

        // skipped, not stats without matches: the reference keeps the matches already seen
        assertThat(reader.read(user, resolved("115"), Set.of(), true)).isInstanceOf(ReadResult.Skipped.class);
    }

    @Test
    void anOldLastReadGivesWayToTheCachedRank() {
        Match first = matches("115").getFirst();
        when(client.lolLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "II", 78, 62, 54)));
        assertThat(reader.ratingDelta(user, resolved("115"), first)).contains(Map.of("lpDelta", 21));

        // games played off stream: an hour later the cache holds Gold I 30 LP
        now.set(now.get().plus(java.time.Duration.ofHours(1)));
        store.clear();
        when(client.lolLeague(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "I", 30, 66, 54)));
        when(client.lolLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "I", 52, 67, 54)));

        assertThat(reader.ratingDelta(user, resolved("115"), first)).contains(Map.of("lpDelta", 22));
    }

    @Test
    void aRecentLastReadWinsOverTheCachedRank() {
        Match first = matches("115").getFirst();
        when(client.lolLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "II", 78, 62, 54)));
        reader.ratingDelta(user, resolved("115"), first);

        now.set(now.get().plus(java.time.Duration.ofMinutes(5)));
        when(client.lolLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "II", 99, 63, 54)));

        // the cache still says 57 LP, the last read 78
        assertThat(reader.ratingDelta(user, resolved("115"), first)).contains(Map.of("lpDelta", 21));
    }

    @Test
    void aDeltaAgainstTheResultIsDropped() {
        Match win = matches("115").getFirst();
        when(client.lolLeagueNow(RiotPlatform.EUW1, PUUID, KEY_ID)).thenReturn(List.of(
                new LeagueEntry("RANKED_SOLO_5x5", "GOLD", "II", 40, 61, 55)));

        assertThat(reader.ratingDelta(user, resolved("115"), win)).isEmpty();
    }
}
