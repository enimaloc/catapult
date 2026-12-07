package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.binding.GameBinding;
import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.event.outbound.OutboundEventPublisher;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.event.outbound.Targets;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.repository.binding.GameBindingRepository;
import fr.enimaloc.catapult.service.binding.GameStateService;
import fr.enimaloc.catapult.service.binding.StreamStateService;
import fr.enimaloc.catapult.service.debug.DebugExchangeRecorder;
import fr.enimaloc.catapult.service.debug.DebugMemberRegistry;
import fr.enimaloc.catapult.service.debug.DebugRecording;
import fr.enimaloc.catapult.service.gameevents.GameEventRouteService;
import fr.enimaloc.catapult.service.gameevents.GameEventsGate;
import fr.enimaloc.catapult.service.gsi.GsiIngestService.Outcome;
import fr.enimaloc.catapult.site.SiteRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class GsiIngestServiceTest {

    private static final String MEMBER = "76561198000000001";
    private static final String TEAMMATE = "76561198000000002";
    private static final String TOKEN = "gsi_" + "a".repeat(43);
    private static final String OLD_TOKEN = "gsi_" + "b".repeat(43);
    private static final UUID DISCORD = UUID.randomUUID();
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final GsiTokenService tokens = mock(GsiTokenService.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final SiteRole siteRole = mock(SiteRole.class);
    private final GameEventsGate gate = mock(GameEventsGate.class);
    private final StreamStateService streams = mock(StreamStateService.class);
    private final GameStateService gameState = mock(GameStateService.class);
    private final GameBindingRepository bindings = mock(GameBindingRepository.class);
    private final GameEventRouteService routes = mock(GameEventRouteService.class);
    private final OutboundEventPublisher publisher = mock(OutboundEventPublisher.class);
    private final DebugRecording debug = mock(DebugRecording.class);
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-07T20:00:00Z"));
    private final Map<UUID, DetectedGame> games = new HashMap<>();

    private UserAccount user;
    private GameBinding binding;
    private GsiStateStore store;
    private GsiIngestService service;
    private final RecentMatchEnds recentEnds = new RecentMatchEnds();

    @BeforeEach
    void setUp() {
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setSteamId(MEMBER);
        user.setBotEnabled(true);
        binding = new GameBinding();
        binding.setUser(user);
        binding.setSourceType(GameBinding.SourceType.STEAM);
        binding.setSourceId("730");
        binding.setTwitchGameId("32399");
        binding.setTwitchGameName("Counter-Strike");
        games.put(user.getId(), new DetectedGame("730", GameBinding.SourceType.STEAM, "Counter-Strike 2"));

        when(tokens.identify(TOKEN)).thenReturn(GsiTokenService.Authentication.of(user.getId()));
        when(tokens.identify(OLD_TOKEN)).thenReturn(GsiTokenService.Authentication.UNKNOWN);
        when(users.findById(user.getId())).thenReturn(Optional.of(user));
        when(siteRole.isActive()).thenReturn(true);
        when(debug.anyMemberInDebug()).thenReturn(true);
        when(gate.rolledOut(user)).thenReturn(true);
        when(streams.isLive(user)).thenReturn(true);
        when(gameState.lastKnownGames()).thenAnswer(inv -> Map.copyOf(games));
        when(bindings.findByUserAndSourceIdAndSourceType(eq(user), anyString(), any()))
                .thenReturn(Optional.of(binding));
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), any())).thenReturn(Targets.NONE);
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.KILL_SCORED)))
                .thenReturn(new Targets(Set.of(DISCORD), false));

        GsiProperties properties = new GsiProperties();
        store = new GsiStateStore(properties, clock);
        service = new GsiIngestService(tokens, store, properties, users, siteRole, gate, streams, gameState,
                bindings, routes, publisher, debug, new Cs2Differ(clock), new Dota2Differ(clock), recentEnds, JSON, clock);
    }

    @Test
    void unknownTokenIsIgnoredWithoutDebug() {
        assertThat(service.receive(payload(kills(3, 1), OLD_TOKEN))).isEqualTo(Outcome.UNKNOWN_TOKEN);
        assertThat(service.receive(bytes("{\"provider\":{\"appid\":730}}"))).isEqualTo(Outcome.UNKNOWN_TOKEN);

        verifyNoInteractions(debug, publisher, users);
        assertThat(store.latest(user.getId(), GsiGame.CS2)).isEmpty();
    }

    @Test
    void unreadableBodies() {
        assertThat(service.receive(bytes("{nope"))).isEqualTo(Outcome.UNREADABLE);
        assertThat(service.receive(bytes("[1,2]"))).isEqualTo(Outcome.UNREADABLE);
        assertThat(service.receive(new byte[0])).isEqualTo(Outcome.UNREADABLE);
    }

    @Test
    void stateIsStoredEvenOffLiveButNoEventIsPublished() {
        when(streams.isLive(user)).thenReturn(false);

        assertThat(service.receive(payload(kills(3, 1), TOKEN))).isEqualTo(Outcome.NOT_LIVE);
        assertThat(service.receive(payload(kills(4, 2), TOKEN))).isEqualTo(Outcome.NOT_LIVE);

        GsiState state = store.latest(user.getId(), GsiGame.CS2).orElseThrow();
        assertThat(state.raw().path("player").path("match_stats").path("kills").asInt()).isEqualTo(4);
        assertThat(state.raw().has("auth")).isFalse();
        assertThat(store.lastAccepted(user.getId(), GsiGame.CS2)).contains(clock.instant());
        verifyNoInteractions(publisher);
    }

    @Test
    void eligibleKillIsPublishedToItsLineTargets() {
        assertThat(service.receive(payload(kills(3, 1), TOKEN))).isEqualTo(Outcome.ACCEPTED);
        assertThat(service.receive(payload(kills(4, 2), TOKEN))).isEqualTo(Outcome.ACCEPTED);

        verify(publisher, times(1)).liveEvent(eq(user), eq("32399"), eq("Counter-Strike"),
                eq(OutboundEventType.KILL_SCORED), anyString(), any(), eq(new Targets(Set.of(DISCORD), false)));
    }

    @Test
    void gsiEndAfterFaceitEndIsNotPublished() {
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.MATCH_ENDED)))
                .thenReturn(new Targets(Set.of(DISCORD), false));
        recentEnds.claim(RecentMatchEnds.Source.FACEIT, user.getId(), 13, 9, clock.instant());

        service.receive(payload((ObjectNode) fixture("cs2/gameover-before"), TOKEN));
        service.receive(payload((ObjectNode) fixture("cs2/gameover-after"), TOKEN));

        verify(publisher, never()).matchEnded(any(), any(), any(), any(), any(), any());
    }

    @Test
    void gsiEndIsPublishedAndClaimedWhenFaceitDidNotTellIt() {
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.MATCH_ENDED)))
                .thenReturn(new Targets(Set.of(DISCORD), false));

        service.receive(payload((ObjectNode) fixture("cs2/gameover-before"), TOKEN));
        service.receive(payload((ObjectNode) fixture("cs2/gameover-after"), TOKEN));

        verify(publisher).matchEnded(eq(user), any(), any(), eq("gsi"), any(), any());
        assertThat(recentEnds.claim(RecentMatchEnds.Source.FACEIT, user.getId(), 13, 9, clock.instant())).isFalse();
    }

    @Test
    void noTargetNoPublish() {
        when(routes.resolve(eq(user), any(), any(), anyBoolean(), eq(EventLineKind.KILL_SCORED)))
                .thenReturn(Targets.NONE);

        service.receive(payload(kills(3, 1), TOKEN));
        assertThat(service.receive(payload(kills(4, 2), TOKEN))).isEqualTo(Outcome.ACCEPTED);

        verifyNoInteractions(publisher);
    }

    @Test
    void foreignPlayerNeverBecomesTheReference() {
        service.receive(payload(kills(3, 1), TOKEN));
        ObjectNode teammate = kills(9, 3);
        ((ObjectNode) teammate.path("player")).put("steamid", TEAMMATE);
        assertThat(service.receive(payload(teammate, TOKEN))).isEqualTo(Outcome.ACCEPTED);
        service.receive(payload(kills(4, 2), TOKEN));

        verify(publisher, times(1)).liveEvent(eq(user), any(), any(), eq(OutboundEventType.KILL_SCORED),
                anyString(), any(), any());
    }

    @Test
    void anotherClientIsAForeignPlayer() {
        ObjectNode other = kills(3, 1);
        ((ObjectNode) other.path("provider")).put("steamid", TEAMMATE);

        assertThat(service.receive(payload(other, TOKEN))).isEqualTo(Outcome.FOREIGN_PLAYER);
    }

    @Test
    void concurrentPayloadsPublishOnce() throws Exception {
        service.receive(payload(kills(3, 1), TOKEN));
        byte[] next = payload(kills(4, 2), TOKEN);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService threads = Executors.newFixedThreadPool(2);
        try {
            List<Future<Outcome>> outcomes = List.of(
                    threads.submit(() -> {
                        start.await();
                        return service.receive(next);
                    }),
                    threads.submit(() -> {
                        start.await();
                        return service.receive(next);
                    }));
            start.countDown();
            for (Future<Outcome> outcome : outcomes) {
                assertThat(outcome.get()).isEqualTo(Outcome.ACCEPTED);
            }
        } finally {
            threads.shutdownNow();
        }

        verify(publisher, times(1)).liveEvent(eq(user), any(), any(), eq(OutboundEventType.KILL_SCORED),
                anyString(), any(), any());
    }

    @Test
    void oldTokenAfterRegenerateIsIgnored() {
        assertThat(service.receive(payload(kills(3, 1), TOKEN))).isEqualTo(Outcome.ACCEPTED);
        when(tokens.identify(TOKEN)).thenReturn(GsiTokenService.Authentication.UNKNOWN);

        assertThat(service.receive(payload(kills(4, 2), TOKEN))).isEqualTo(Outcome.UNKNOWN_TOKEN);
        verifyNoInteractions(publisher);
    }

    /** The lookups of tokens not remembered are full: the payload is held back, not taken as a stranger's. */
    @Test
    void aTokenWhoseLookupIsRefusedIsRateLimited() {
        when(tokens.identify(TOKEN)).thenReturn(GsiTokenService.Authentication.LIMITED);

        assertThat(service.receive(payload(kills(3, 1), TOKEN))).isEqualTo(Outcome.RATE_LIMITED);
        verifyNoInteractions(publisher);
    }

    @Test
    void anyStringUnderAuthIsTheToken() {
        ObjectNode state = kills(3, 1);
        state.putObject("auth").put("key", TOKEN);

        assertThat(service.receive(bytes(state.toString()))).isEqualTo(Outcome.ACCEPTED);
    }

    @Test
    void rateLimitedPayloadsAreIgnored() {
        for (int i = 0; i < 5; i++) {
            assertThat(service.receive(payload(kills(3, 1), TOKEN))).isEqualTo(Outcome.ACCEPTED);
        }

        assertThat(service.receive(payload(kills(4, 2), TOKEN))).isEqualTo(Outcome.RATE_LIMITED);
        assertThat(store.latest(user.getId(), GsiGame.CS2).orElseThrow().raw()
                .path("player").path("match_stats").path("kills").asInt()).isEqualTo(3);
        verifyNoInteractions(publisher);

        clock.advance(Duration.ofSeconds(1));
        assertThat(service.receive(payload(kills(4, 2), TOKEN))).isEqualTo(Outcome.ACCEPTED);
    }

    @Test
    void unknownGameIsIgnored() {
        ObjectNode state = kills(3, 1);
        ((ObjectNode) state.path("provider")).put("appid", 440);

        assertThat(service.receive(payload(state, TOKEN))).isEqualTo(Outcome.UNKNOWN_GAME);
        assertThat(store.latest(user.getId(), GsiGame.CS2)).isEmpty();
    }

    @Test
    void ineligibleMembers() {
        when(siteRole.isActive()).thenReturn(false);
        assertThat(service.receive(payload(kills(3, 1), TOKEN))).isEqualTo(Outcome.STANDBY);
        when(siteRole.isActive()).thenReturn(true);

        when(gate.rolledOut(user)).thenReturn(false);
        assertThat(service.receive(payload(kills(3, 1), TOKEN))).isEqualTo(Outcome.EXPERIMENT_CLOSED);
        when(gate.rolledOut(user)).thenReturn(true);
        // the rollout is remembered a while
        assertThat(service.receive(payload(kills(3, 1), TOKEN))).isEqualTo(Outcome.EXPERIMENT_CLOSED);
        clock.advance(Duration.ofSeconds(31));

        user.setBotEnabled(false);
        assertThat(service.receive(payload(kills(4, 2), TOKEN))).isEqualTo(Outcome.BOT_OFF);

        verifyNoInteractions(publisher);
    }

    @Test
    void aLiveMemberIsReadOnceInAWhile() {
        for (int i = 0; i < 4; i++) {
            assertThat(service.receive(payload(kills(3 + i, 1 + i), TOKEN))).isEqualTo(Outcome.ACCEPTED);
            clock.advance(Duration.ofSeconds(5));
        }
        verify(users, times(1)).findById(user.getId());
        verify(gate, times(1)).rolledOut(user);

        clock.advance(Duration.ofSeconds(15));
        service.receive(payload(kills(7, 5), TOKEN));
        verify(users, times(2)).findById(user.getId());
        verify(gate, times(2)).rolledOut(user);
    }

    @Test
    void anOffLiveMemberNeverHasTheirRolloutRead() {
        when(streams.isLive(user)).thenReturn(false);

        service.receive(payload(kills(3, 1), TOKEN));
        service.receive(payload(kills(4, 2), TOKEN));

        verify(gate, never()).rolledOut(any());
    }

    @Test
    void unknownTokensAreRateLimitedBeforeTheirLookup() {
        for (int i = 0; i < 5; i++) {
            assertThat(service.receive(payload(kills(3, 1), OLD_TOKEN))).isEqualTo(Outcome.UNKNOWN_TOKEN);
        }

        assertThat(service.receive(payload(kills(3, 1), OLD_TOKEN))).isEqualTo(Outcome.RATE_LIMITED);
        verify(tokens, times(5)).identify(OLD_TOKEN);
        verifyNoInteractions(debug);
    }

    @Test
    void anotherClientsStateIsNotKept() {
        ObjectNode other = kills(3, 1);
        ((ObjectNode) other.path("provider")).put("steamid", TEAMMATE);

        assertThat(service.receive(payload(other, TOKEN))).isEqualTo(Outcome.FOREIGN_PLAYER);
        assertThat(store.latest(user.getId(), GsiGame.CS2)).isEmpty();
        assertThat(store.lastAccepted(user.getId(), GsiGame.CS2)).isEmpty();
    }

    @Test
    void anOlderStateNeverReplacesANewerOne() {
        Instant first = clock.instant();
        store.put(user.getId(), new GsiState(GsiGame.CS2, kills(4, 2), first.plusSeconds(1)));
        store.put(user.getId(), new GsiState(GsiGame.CS2, kills(3, 1), first));

        GsiState kept = store.latest(user.getId(), GsiGame.CS2).orElseThrow();
        assertThat(kept.receivedAt()).isEqualTo(first.plusSeconds(1));
        assertThat(kept.raw().path("player").path("match_stats").path("kills").asInt()).isEqualTo(4);
        assertThat(store.lastAccepted(user.getId(), GsiGame.CS2)).contains(first.plusSeconds(1));
    }

    @Test
    void aFailedSendIsRecorded() {
        doThrow(new IllegalStateException("queue full")).when(publisher).liveEvent(any(), any(), any(), any(), any(),
                any(), any());

        service.receive(payload(kills(3, 1), TOKEN));
        assertThat(service.receive(payload(kills(4, 2), TOKEN))).isEqualTo(Outcome.ACCEPTED);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<Supplier<String>> operations = ArgumentCaptor.forClass(Supplier.class);
        verify(debug, atLeastOnce()).inbound(eq(user.getId()), eq("gsi"), eq("POST"), any(), any(), any(),
                operations.capture());
        assertThat(operations.getAllValues().stream().map(Supplier::get))
                .contains("gsi.event.kill.scored.failed")
                .doesNotContain("gsi.event.kill.scored.sent");
    }

    @Test
    void ignoredCardOrOtherDetectedGameEmitsNothing() {
        service.receive(payload(kills(3, 1), TOKEN));
        binding.setIgnored(true);
        assertThat(service.receive(payload(kills(4, 2), TOKEN))).isEqualTo(Outcome.CARD_IGNORED);

        binding.setIgnored(false);
        games.put(user.getId(), new DetectedGame("570", GameBinding.SourceType.STEAM, "Dota 2"));
        assertThat(service.receive(payload(kills(5, 3), TOKEN))).isEqualTo(Outcome.GAME_NOT_DETECTED);

        games.put(user.getId(), new DetectedGame("730", GameBinding.SourceType.XBOX, "Counter-Strike 2"));
        assertThat(service.receive(payload(kills(6, 4), TOKEN))).isEqualTo(Outcome.GAME_NOT_DETECTED);

        games.remove(user.getId());
        assertThat(service.receive(payload(kills(7, 5), TOKEN))).isEqualTo(Outcome.GAME_NOT_DETECTED);

        verifyNoInteractions(publisher);
    }

    @Test
    void debugRecordsAcceptedIgnoredAndEvents() {
        service.receive(payload(kills(3, 1), TOKEN));
        service.receive(payload(kills(4, 2), TOKEN));
        when(streams.isLive(user)).thenReturn(false);
        service.receive(payload(kills(5, 3), TOKEN));

        ArgumentCaptor<URI> uris = ArgumentCaptor.forClass(URI.class);
        ArgumentCaptor<String> bodies = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> errors = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Supplier<String>> operations = ArgumentCaptor.forClass(Supplier.class);
        verify(debug, atLeastOnce()).inbound(eq(user.getId()), eq("gsi"), eq("POST"), uris.capture(),
                bodies.capture(), errors.capture(), operations.capture());
        List<String> names = operations.getAllValues().stream().map(Supplier::get).toList();

        assertThat(names).contains("gsi.accepted", "gsi.event.kill.scored.sent", "gsi.not_live",
                "gsi.event.kill.scored.not_live");
        assertThat(uris.getAllValues()).contains(URI.create("gsi://cs2"));
        assertThat(bodies.getAllValues()).noneMatch(body -> body != null && body.contains(TOKEN));
        int notLive = names.indexOf("gsi.not_live");
        assertThat(errors.getAllValues().get(notLive)).isEqualTo("NOT_LIVE");
        assertThat(errors.getAllValues().get(names.indexOf("gsi.accepted"))).isNull();
    }

    @Test
    void debugOffRecordsNothing() {
        DebugMemberRegistry registry = mock(DebugMemberRegistry.class);
        DebugExchangeRecorder recorder = mock(DebugExchangeRecorder.class);
        // another member is in debug mode, this one is not
        when(registry.hasAny()).thenReturn(true);
        when(registry.modeOf(any())).thenReturn(Optional.empty());
        GsiIngestService quiet = new GsiIngestService(tokens, store, new GsiProperties(), users, siteRole, gate,
                streams, gameState, bindings, routes, publisher, new DebugRecording(registry, recorder),
                new Cs2Differ(clock), new Dota2Differ(clock), recentEnds, JSON, clock);

        quiet.receive(payload(kills(3, 1), TOKEN));
        assertThat(quiet.receive(payload(kills(4, 2), TOKEN))).isEqualTo(Outcome.ACCEPTED);

        verify(publisher).liveEvent(any(), any(), any(), eq(OutboundEventType.KILL_SCORED), any(), any(), any());
        verifyNoInteractions(recorder);
    }

    @Test
    void stateExpiresAfterItsTtl() {
        service.receive(payload(kills(3, 1), TOKEN));
        clock.advance(Duration.ofSeconds(601));

        assertThat(store.latest(user.getId(), GsiGame.CS2)).isEmpty();
        // a payload after the expiry is a new reference: nothing told
        service.receive(payload(kills(4, 2), TOKEN));
        verifyNoInteractions(publisher);
    }

    @Test
    void storeListenersSeeEveryStoredState() {
        List<GsiState> seen = new java.util.concurrent.CopyOnWriteArrayList<>();
        store.onState((id, state) -> seen.add(state));

        service.receive(payload(kills(3, 1), TOKEN));

        assertThat(seen).hasSize(1);
        assertThat(seen.getFirst().raw().has("auth")).isFalse();
        verify(publisher, never()).liveEvent(any(), any(), any(), any(), any(), any(), any());
    }

    // ---------------------------------------------------------------- payloads

    /** A live competitive CS2 payload of the member with {@code kills} in the match and {@code roundKills}. */
    private static ObjectNode kills(int kills, int roundKills) {
        ObjectNode state = (ObjectNode) fixture("cs2/kills-before");
        ObjectNode player = (ObjectNode) state.path("player");
        ((ObjectNode) player.path("match_stats")).put("kills", kills);
        ((ObjectNode) player.path("state")).put("round_kills", roundKills);
        return state;
    }

    private static byte[] payload(ObjectNode state, String token) {
        ObjectNode copy = state.deepCopy();
        copy.putObject("auth").put("token", token);
        return bytes(copy.toString());
    }

    private static byte[] bytes(String body) {
        return body.getBytes(StandardCharsets.UTF_8);
    }

    private static JsonNode fixture(String name) {
        try (InputStream in = GsiIngestServiceTest.class.getResourceAsStream("/gsi/" + name + ".json")) {
            return JSON.readTree(in);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    static final class MutableClock extends Clock {
        private volatile Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
