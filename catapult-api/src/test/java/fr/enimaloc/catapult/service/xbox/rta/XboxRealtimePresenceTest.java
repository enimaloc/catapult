package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.debug.DebugExchangeRecorder;
import fr.enimaloc.catapult.service.debug.DebugMemberRegistry;
import fr.enimaloc.catapult.domain.debug.DebugExchange.Direction;
import fr.enimaloc.catapult.service.debug.RawExchange;
import fr.enimaloc.catapult.simulation.SimulationGate;
import fr.enimaloc.catapult.site.SiteRole;
import fr.enimaloc.catapult.site.SiteRoleChangedEvent;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SuppressWarnings("unchecked")
class XboxRealtimePresenceTest {

    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final OAuthTokenRepository tokens = mock(OAuthTokenRepository.class);
    private final XboxUserTokenService tokenService = mock(XboxUserTokenService.class);
    private final XboxRealtimeGate gate = mock(XboxRealtimeGate.class);
    private final SiteRole siteRole = mock(SiteRole.class);
    private final ObjectProvider<SimulationGate> simulation = mock(ObjectProvider.class);
    private final DebugMemberRegistry debugMembers = mock(DebugMemberRegistry.class);
    private final DebugExchangeRecorder debugRecorder = mock(DebugExchangeRecorder.class);
    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-01T10:00:00Z"));

    /** Every connection the manager built, with the onClosed it was given. */
    private final List<Built> built = new ArrayList<>();
    private final Map<UUID, UserAccount> eligible = new HashMap<>();
    private final List<Boolean> richPresences = new ArrayList<>();

    private XboxRealtimePresence manager;

    private record Built(XboxPresenceState state, XboxRtaConnection connection,
                         Consumer<XboxRtaConnection.CloseCause> onClosed, XboxRtaConnection.FrameTap tap) {}

    @BeforeEach
    void setup() {
        when(siteRole.isActive()).thenReturn(true);
        when(users.findByBotEnabledTrueAndStatus(UserAccount.Status.ACTIVE)).thenAnswer(i -> List.copyOf(eligible.values()));
        when(tokenService.expiryOf(any())).thenReturn(Optional.empty());
        manager = new XboxRealtimePresence(users, tokens, tokenService, gate, siteRole, simulation,
            new SimpleMeterRegistry(), debugMembers, debugRecorder, clock);
        manager.connectionFactory = (state, onClosed, tap, richPresence) -> {
            XboxRtaConnection connection = mock(XboxRtaConnection.class);
            built.add(new Built(state, connection, onClosed, tap));
            richPresences.add(richPresence);
            return connection;
        };
    }

    private UserAccount member(String twitchId) {
        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setTwitchId(twitchId);
        eligible.put(user.getId(), user);
        when(tokens.findByUserAndProvider(user, OAuthToken.Provider.XBOX)).thenReturn(Optional.of(new OAuthToken()));
        when(gate.variantOf(user)).thenReturn(XboxPresenceVariant.DEVICES);
        when(tokenService.getToken(user)).thenReturn(Optional.of(new XboxUserTokenService.XstsSession("t", "h", "1")));
        return user;
    }

    @Test
    void opensForEligibleMembers() {
        UserAccount a = member("1");
        UserAccount b = member("2");

        manager.reconcile();

        assertThat(built).hasSize(2);
        built.forEach(b1 -> verify(b1.connection()).start(any()));
        assertThat(manager.stateFor(a.getId())).isPresent();
        assertThat(manager.stateFor(b.getId())).isPresent();
    }

    @Test
    void reconcile_opensASocketForEveryNonControlVariant_andRemembersIt() {
        UserAccount a = member("1");
        when(gate.variantOf(a)).thenReturn(XboxPresenceVariant.PEOPLEHUB);
        UserAccount c = member("2");
        when(gate.variantOf(c)).thenReturn(XboxPresenceVariant.CONTROL);

        manager.reconcile();

        assertThat(built).hasSize(1);
        assertThat(manager.variantFor(a.getId())).isEqualTo(XboxPresenceVariant.PEOPLEHUB);
        assertThat(manager.variantFor(c.getId())).isEqualTo(XboxPresenceVariant.CONTROL);

        when(gate.variantOf(a)).thenReturn(XboxPresenceVariant.RICHPRESENCE);
        manager.reconcile();

        assertThat(built).hasSize(2);
        verify(built.get(0).connection()).close();
        assertThat(manager.variantFor(a.getId())).isEqualTo(XboxPresenceVariant.RICHPRESENCE);
    }

    @Test
    void onlyTheRichpresenceVariantFollowsRichpresenceOnItsSocket() {
        UserAccount a = member("1");
        when(gate.variantOf(a)).thenReturn(XboxPresenceVariant.RICHPRESENCE);
        UserAccount b = member("2");
        when(gate.variantOf(b)).thenReturn(XboxPresenceVariant.FRIEND);

        manager.reconcile();

        assertThat(richPresences).containsExactlyInAnyOrder(true, false);
    }

    @Test
    void membersInGivesEachMembersXuid() {
        UserAccount a = member("1");
        when(gate.variantOf(a)).thenReturn(XboxPresenceVariant.FRIEND);
        UserAccount b = member("2");

        manager.reconcile();

        assertThat(manager.membersIn(XboxPresenceVariant.FRIEND)).isEqualTo(Map.of(a.getId(), "1"));
        assertThat(manager.membersIn(XboxPresenceVariant.DEVICES)).containsOnlyKeys(b.getId());
    }

    @Test
    void borrowerUsesTheSourceToken_butItsOwnState_andTwoBorrowersShareOneSource() {
        UserAccount source = new UserAccount();
        source.setId(UUID.randomUUID());
        source.setTwitchId("m900");
        when(tokens.findByUserAndProvider(source, OAuthToken.Provider.XBOX)).thenReturn(Optional.of(new OAuthToken()));
        when(tokenService.getToken(source)).thenReturn(Optional.of(new XboxUserTokenService.XstsSession("t", "h", "777")));
        UserAccount a = member("m1");
        UserAccount b = member("m2");
        when(tokens.findByUserAndProvider(a, OAuthToken.Provider.XBOX)).thenReturn(Optional.empty());
        when(tokens.findByUserAndProvider(b, OAuthToken.Provider.XBOX)).thenReturn(Optional.empty());
        when(simulation.getIfAvailable()).thenReturn(null);
        manager.setLinkHolder(user -> user.getTwitchId().startsWith("m") && !user.equals(source) ? source : user);

        manager.reconcile();

        assertThat(built).hasSize(2);
        verify(tokenService, times(2)).getToken(source);
        verify(tokenService, never()).getToken(a);
        assertThat(manager.stateFor(a.getId())).isPresent();
        assertThat(manager.stateFor(a.getId()).get()).isNotSameAs(manager.stateFor(b.getId()).get());
        assertThat(manager.membersIn(XboxPresenceVariant.DEVICES)).containsEntry(a.getId(), "777");
    }

    @Test
    void keepsAnOpenConnection() {
        member("1");

        manager.reconcile();
        manager.reconcile();

        assertThat(built).hasSize(1);
    }

    @Test
    void skipsMembersOutsideTheGate() {
        UserAccount a = member("1");
        when(gate.variantOf(a)).thenReturn(XboxPresenceVariant.CONTROL);

        manager.reconcile();

        assertThat(built).isEmpty();
        assertThat(manager.stateFor(a.getId())).isEmpty();
    }

    @Test
    void skipsMembersWithoutXboxToken() {
        UserAccount a = member("1");
        when(tokens.findByUserAndProvider(a, OAuthToken.Provider.XBOX)).thenReturn(Optional.empty());

        manager.reconcile();

        assertThat(built).isEmpty();
    }

    @Test
    void skipsFictitiousMembers() {
        member("mock-42");

        manager.reconcile();

        assertThat(built).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"bot-off", "gate-closed", "token-removed"})
    void closesWhenMemberLeaves(String how) {
        UserAccount a = member("1");
        manager.reconcile();
        XboxRtaConnection connection = built.getFirst().connection();

        switch (how) {
            case "bot-off" -> eligible.remove(a.getId());
            case "gate-closed" -> when(gate.variantOf(a)).thenReturn(XboxPresenceVariant.CONTROL);
            default -> when(tokens.findByUserAndProvider(a, OAuthToken.Provider.XBOX)).thenReturn(Optional.empty());
        }
        manager.reconcile();

        verify(connection).close();
        assertThat(manager.stateFor(a.getId())).isEmpty();
    }

    @Test
    void passiveInstanceClosesAllAndOpensNothing() {
        member("1");
        manager.reconcile();
        XboxRtaConnection connection = built.getFirst().connection();

        manager.onSiteRoleChanged(new SiteRoleChangedEvent(this, false));
        verify(connection).close();

        when(siteRole.isActive()).thenReturn(false);
        manager.reconcile();

        assertThat(built).hasSize(1);
    }

    @Test
    void activeInstanceReconcilesAtOnce() {
        member("1");

        manager.onSiteRoleChanged(new SiteRoleChangedEvent(this, true));

        assertThat(built).hasSize(1);
    }

    @Test
    void tokenFailureBacksOff() {
        UserAccount a = member("1");
        when(tokenService.getToken(a)).thenReturn(Optional.empty());

        manager.reconcile();
        manager.reconcile();
        verify(tokenService, times(1)).getToken(a);

        clock.advance(Duration.ofSeconds(30));
        manager.reconcile();
        verify(tokenService, times(2)).getToken(a);
        assertThat(built).isEmpty();
    }

    @Test
    void reopensAfterRemoteClose() {
        UserAccount a = member("1");
        manager.reconcile();
        Built first = built.getFirst();
        when(first.connection().closed()).thenReturn(true);

        first.onClosed().accept(XboxRtaConnection.CloseCause.REMOTE_CLOSE);
        manager.reconcile();
        assertThat(built).hasSize(1);

        clock.advance(Duration.ofSeconds(30));
        manager.reconcile();

        assertThat(built).hasSize(2);
        assertThat(built.get(1).state()).isSameAs(first.state());
        assertThat(manager.stateFor(a.getId())).containsSame(first.state());
    }

    @Test
    void renewsTheSocketBeforeTheTokenExpires() {
        UserAccount a = member("1");
        when(tokenService.expiryOf(a.getId())).thenReturn(Optional.of(clock.instant().plus(Duration.ofHours(16))));
        manager.reconcile();
        XboxRtaConnection first = built.getFirst().connection();

        clock.advance(Duration.ofHours(15).plusMinutes(50));
        manager.reconcile();
        verify(first, never()).close();

        clock.advance(Duration.ofMinutes(7));
        manager.reconcile();

        verify(first).close();
        assertThat(built).hasSize(2);
    }

    @Test
    void debuggedMemberFramesAreRecorded() {
        UserAccount a = member("1");
        manager.reconcile();
        XboxRtaConnection.FrameTap tap = built.getFirst().tap();

        tap.received("[3,0,\"Scarlett:true\"]");
        verify(debugRecorder, never()).record(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any());

        when(debugMembers.modeOf(a.getId())).thenReturn(Optional.of(new DebugMemberRegistry.DebugMode(a.getId(), false)));
        tap.sent("[1,1,\"http://x\"]");
        tap.received("[3,0,\"Scarlett:true\"]");

        org.mockito.ArgumentCaptor<RawExchange> raw = org.mockito.ArgumentCaptor.forClass(RawExchange.class);
        verify(debugRecorder).record(org.mockito.ArgumentMatchers.eq(a.getId()), org.mockito.ArgumentMatchers.eq(Direction.OUT),
            raw.capture(), org.mockito.ArgumentMatchers.eq("rta.subscribe"), org.mockito.ArgumentMatchers.eq(false),
            org.mockito.ArgumentMatchers.eq("xbox"));
        assertThat(raw.getValue().requestHeaders()).isNull();
        verify(debugRecorder).record(org.mockito.ArgumentMatchers.eq(a.getId()), org.mockito.ArgumentMatchers.eq(Direction.IN),
            any(), org.mockito.ArgumentMatchers.eq("rta.event"), org.mockito.ArgumentMatchers.eq(false),
            org.mockito.ArgumentMatchers.eq("xbox"));
    }

    @Test
    void friendSocketFramesAreRecordedForTheDebuggedMember() {
        UUID a = UUID.randomUUID();
        manager.recordFriendFrame(a, false, "[3,40,{}]");
        verify(debugRecorder, never()).record(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any());

        when(debugMembers.modeOf(a)).thenReturn(Optional.of(new DebugMemberRegistry.DebugMode(a, false)));
        manager.recordFriendFrame(a, true, "[1,1,\"https://userpresence.xboxlive.com/users/xuid(1)/richpresence\"]");
        manager.recordFriendFrame(a, true, "[2,2,40]");
        manager.recordFriendFrame(a, false, "[1,1,0,40,{}]");
        manager.recordFriendFrame(a, false, "[3,40,{}]");
        manager.recordFriendClose(a, XboxFriendConnection.CloseCause.IDLE);

        for (String[] expected : new String[][] {{"OUT", "rta.friend.subscribe"}, {"OUT", "rta.friend.unsubscribe"},
            {"IN", "rta.friend.ack"}, {"IN", "rta.friend.event"}, {"IN", "rta.friend.closed"}}) {
            verify(debugRecorder).record(org.mockito.ArgumentMatchers.eq(a),
                org.mockito.ArgumentMatchers.eq(Direction.valueOf(expected[0])), any(),
                org.mockito.ArgumentMatchers.eq(expected[1]), org.mockito.ArgumentMatchers.eq(false),
                org.mockito.ArgumentMatchers.eq("xbox"));
        }
        org.mockito.ArgumentCaptor<RawExchange> raw = org.mockito.ArgumentCaptor.forClass(RawExchange.class);
        verify(debugRecorder).record(org.mockito.ArgumentMatchers.eq(a), any(), raw.capture(),
            org.mockito.ArgumentMatchers.eq("rta.friend.closed"), org.mockito.ArgumentMatchers.anyBoolean(), any());
        assertThat(new String(raw.getValue().responseBody(), java.nio.charset.StandardCharsets.UTF_8)).isEqualTo("IDLE");
    }

    @Test
    void observationFramesAreRecordedUnderTheirVariant() {
        UUID a = UUID.randomUUID();
        manager.recordObservedFrame(a, "friend", false, "[3,40,{}]");
        verify(debugRecorder, never()).record(any(), any(), any(), any(), org.mockito.ArgumentMatchers.anyBoolean(), any());

        when(debugMembers.modeOf(a)).thenReturn(Optional.of(new DebugMemberRegistry.DebugMode(a, false)));
        manager.recordObservedFrame(a, "richpresence", true, "[1,1,\"https://userpresence.xboxlive.com/users/xuid(1)/devices\"]");
        manager.recordObservedFrame(a, "richpresence", false, "[1,1,0,40,{}]");
        manager.recordObservedFrame(a, "friend", false, "[3,40,{}]");
        manager.recordObservedClose(a, "friend", "IDLE");

        for (String[] expected : new String[][] {{"OUT", "rta.observe.richpresence.subscribe"},
            {"IN", "rta.observe.richpresence.ack"}, {"IN", "rta.observe.friend.event"},
            {"IN", "rta.observe.friend.closed"}}) {
            verify(debugRecorder).record(org.mockito.ArgumentMatchers.eq(a),
                org.mockito.ArgumentMatchers.eq(Direction.valueOf(expected[0])), any(),
                org.mockito.ArgumentMatchers.eq(expected[1]), org.mockito.ArgumentMatchers.eq(false),
                org.mockito.ArgumentMatchers.eq("xbox"));
        }
    }

    @Test
    void framesAreNamedByTheirType() {
        assertThat(XboxRealtimePresence.operationOf("[1,1,0,42,{}]")).isEqualTo("rta.ack");
        assertThat(XboxRealtimePresence.operationOf("[1,1,1015,\"refused\"]")).isEqualTo("rta.ack.refused");
        assertThat(XboxRealtimePresence.operationOf("[3,42,{\"devices\":[]}]")).isEqualTo("rta.event");
        assertThat(XboxRealtimePresence.operationOf("[4,1]")).isEqualTo("rta.resync");
        assertThat(XboxRealtimePresence.operationOf("[9]")).isEqualTo("rta.frame");
        assertThat(XboxRealtimePresence.operationOf("not json")).isEqualTo("rta.frame");
    }

    @Test
    void onClosedDoesNotWaitForAReconcileInProgress() throws Exception {
        member("1");
        manager.reconcile();
        Built first = built.getFirst();

        java.util.concurrent.CountDownLatch held = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        Thread holder = new Thread(() -> {
            synchronized (manager) {
                held.countDown();
                try {
                    release.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        });
        holder.start();
        held.await();
        try {
            java.util.concurrent.CompletableFuture<Void> closing = java.util.concurrent.CompletableFuture.runAsync(
                () -> first.onClosed().accept(XboxRtaConnection.CloseCause.REMOTE_CLOSE));
            closing.get(2, java.util.concurrent.TimeUnit.SECONDS);
        } finally {
            release.countDown();
            holder.join();
        }
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneId.of("UTC");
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
