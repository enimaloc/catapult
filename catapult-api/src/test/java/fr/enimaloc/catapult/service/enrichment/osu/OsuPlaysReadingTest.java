package fr.enimaloc.catapult.service.enrichment.osu;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.enrichment.GameEnrichmentCacheEntry;
import fr.enimaloc.catapult.domain.osu.OsuAccount;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.enrichment.GameEnrichmentCacheRepository;
import fr.enimaloc.catapult.repository.osu.OsuAccountRepository;
import fr.enimaloc.catapult.service.enrichment.EnrichmentCache;
import fr.enimaloc.catapult.service.enrichment.EnrichmentProperties;
import fr.enimaloc.catapult.service.enrichment.blizzard.BlizzardStatsService;
import fr.enimaloc.catapult.service.enrichment.bungie.BungieStatsService;
import fr.enimaloc.catapult.service.enrichment.chess.ChessStatsService;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitStatsService;
import fr.enimaloc.catapult.service.enrichment.hypixel.HypixelStatsService;
import fr.enimaloc.catapult.service.enrichment.riot.RiotStatsService;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellStatsService;
import fr.enimaloc.catapult.service.gameevents.PollerShare;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.gameevents.StatsReader;
import fr.enimaloc.catapult.service.gameevents.StatsReader.ReadResult;
import fr.enimaloc.catapult.service.gameevents.StatsReader.Resolved;
import fr.enimaloc.catapult.service.gameevents.readers.PublisherReaders;
import fr.enimaloc.catapult.service.osu.OsuCredentialsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.ExpectedCount.manyTimes;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * An osu! reading that wants the plays, with the real limiter (1.2 s between two calls) and pacer: the stats cache
 * misses in the same reading, so the stats take limiter slots that a play read never waiting must not be refused.
 */
class OsuPlaysReadingTest {

    private static final long OSU_ID = 7_562_902L;
    private static final String API = "https://osu.ppy.sh/api/v2";
    private static final Instant NOW = Instant.parse("2026-11-23T10:00:00Z");

    private final GameEnrichmentCacheRepository repository = mock(GameEnrichmentCacheRepository.class);
    private final Map<String, GameEnrichmentCacheEntry> store = new ConcurrentHashMap<>();
    private final OsuTokenService tokens = mock(OsuTokenService.class);
    private final OsuCredentialsService credentials = mock(OsuCredentialsService.class);
    private final OsuAccountRepository accounts = mock(OsuAccountRepository.class);
    private final PollerShare share = mock(PollerShare.class);
    private final EnrichmentProperties properties = new EnrichmentProperties();
    private final DetectedGame game = new DetectedGame("y", GameBinding.SourceType.MANUAL, "osu!");
    private final AtomicReference<Instant> now = new AtomicReference<>(NOW);
    private final Clock clock = new Clock() {
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now.get(); }
    };
    private MockRestServiceServer server;
    private StatsReader reader;
    private UserAccount user;

    private static String fixture(String name) throws IOException {
        return Files.readString(Path.of("src/test/resources/enrichment/osu/" + name), StandardCharsets.UTF_8);
    }

    @BeforeEach
    void setUp() throws IOException {
        when(repository.findBySourceAndLookupKey(anyString(), anyString())).thenAnswer(inv ->
                Optional.ofNullable(store.get(inv.getArgument(0) + "|" + inv.getArgument(1))));
        when(repository.save(any(GameEnrichmentCacheEntry.class))).thenAnswer(inv -> {
            GameEnrichmentCacheEntry e = inv.getArgument(0);
            store.put(e.getSource() + "|" + e.getLookupKey(), e);
            return e;
        });
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).ignoreExpectOrder(true).build();
        server.expect(manyTimes(), requestTo(API + "/me"))
                .andRespond(withSuccess(fixture("me.json"), MediaType.APPLICATION_JSON));
        server.expect(manyTimes(), requestTo(API + "/users/" + OSU_ID + "/scores/recent?include_fails=0&limit=5&mode=osu"))
                .andRespond(withSuccess(fixture("scores-recent.json"), MediaType.APPLICATION_JSON));
        server.expect(manyTimes(), requestTo(API + "/users/" + OSU_ID + "/scores/recent?include_fails=1&limit=5&mode=osu"))
                .andRespond(withSuccess(fixture("scores-recent.json"), MediaType.APPLICATION_JSON));
        // a limiter whose waits take no time: the clock stands still, so the next free slot stays 1.2 s away
        OsuRateLimiter limiter = new OsuRateLimiter(properties, clock, duration -> { });
        when(credentials.current()).thenReturn(Optional.of(new OsuCredentialsService.Credentials("12345", "s")));
        when(credentials.available()).thenReturn(true);
        HttpOsuClient client = new HttpOsuClient(builder.build(), credentials, limiter, clock);
        OsuStatsService osu = new OsuStatsService(new EnrichmentCache(repository, properties,
                JsonMapper.builder().build()), client, tokens, credentials, accounts, properties,
                new OsuPlayerPacer(clock));
        reader = new PublisherReaders(mock(BlizzardStatsService.class), mock(BungieStatsService.class),
                mock(RiotStatsService.class), mock(FaceitStatsService.class), mock(ChessStatsService.class), osu,
                mock(HypixelStatsService.class), mock(SupercellStatsService.class), share).reader(ProviderKey.OSU);

        user = new UserAccount();
        user.setId(UUID.randomUUID());
        OsuAccount account = new OsuAccount(user.getId());
        account.setOsuUserId(OSU_ID);
        account.setUsername("Inspector");
        account.setPlaymode("osu");
        account.setRefreshTokenEnc("enc");
        when(accounts.findById(user.getId())).thenReturn(Optional.of(account));
        when(tokens.accessToken(user.getId())).thenReturn(Optional.of("token"));
        when(share.tryAcquire(any())).thenReturn(true);
    }

    @Test
    void thePlaysAreReadEvenWhenTheStatsCacheMissesInTheSameReading() {
        Resolved target = reader.resolve(user, game, "3012").orElseThrow();
        // later: the stats cache and the pacer's minute are over, the limiter is free again
        store.clear();
        now.set(NOW.plusSeconds(61));

        ReadResult result = reader.read(user, target, Set.of(), true);

        assertThat(result).isInstanceOf(ReadResult.Ok.class);
        assertThat(((ReadResult.Ok) result).snapshot().matches()).hasSize(2);
        assertThat(((ReadResult.Ok) result).snapshot().stats()).isNotEmpty();
    }
}
