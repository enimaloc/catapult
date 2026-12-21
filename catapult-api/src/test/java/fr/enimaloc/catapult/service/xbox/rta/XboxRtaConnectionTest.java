package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.net.URI;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class XboxRtaConnectionTest {

    private static final XboxUserTokenService.XstsSession SESSION =
        new XboxUserTokenService.XstsSession("tok", "hash", "123");

    private final XboxPresenceState state = new XboxPresenceState();
    private final WebSocket socket = mock(WebSocket.class);
    private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
    private final List<XboxRtaConnection.CloseCause> closes = new ArrayList<>();

    private String authorization;
    private URI openedUri;
    private WebSocket.Listener listener;
    private XboxRtaConnection connection;

    @BeforeEach
    void setup() {
        when(socket.sendText(any(), anyBoolean())).thenReturn(CompletableFuture.completedFuture(socket));
        when(socket.sendPing(any())).thenReturn(CompletableFuture.completedFuture(socket));
        doReturn(mock(java.util.concurrent.ScheduledFuture.class))
            .when(scheduler).scheduleAtFixedRate(any(), anyLong(), anyLong(), any());
        XboxRtaConnection.Opener opener = (uri, auth, l) -> {
            openedUri = uri;
            authorization = auth;
            listener = l;
            return CompletableFuture.completedFuture(socket);
        };
        connection = new XboxRtaConnection(state, opener, scheduler, Duration.ofSeconds(60), closes::add);
    }

    private void startAndOpen() {
        connection.start(SESSION);
        listener.onOpen(socket);
    }

    private void receive(String text) {
        listener.onText(socket, text, true);
    }

    private Runnable pingTick() {
        ArgumentCaptor<Runnable> tick = ArgumentCaptor.forClass(Runnable.class);
        verify(scheduler).scheduleAtFixedRate(tick.capture(), eq(60_000L), eq(60_000L), eq(TimeUnit.MILLISECONDS));
        return tick.getValue();
    }

    private void storeClean() {
        state.storeIfUnchanged(state.generation(), List.of(new XboxActiveTitle("1", "Halo")));
    }

    @Test
    void sendsSubscriptionOnOpen() {
        startAndOpen();

        assertThat(openedUri).isEqualTo(URI.create("wss://rta.xboxlive.com/connect"));
        assertThat(authorization).isEqualTo("XBL3.0 x=hash;tok");
        verify(socket).sendText(RtaFrames.subscribe(1, RtaFrames.presenceResource("123")), true);
    }

    private XboxRtaConnection richConnection() {
        XboxRtaConnection.Opener opener = (uri, auth, l) -> {
            listener = l;
            return CompletableFuture.completedFuture(socket);
        };
        return new XboxRtaConnection(state, opener, scheduler, Duration.ofSeconds(60), closes::add,
            XboxRtaConnection.FrameTap.NONE, true, java.util.Set.of("1626579248"));
    }

    private static final String HALO_DETAILS =
        "{\"presenceState\":\"Online\",\"presenceDetails\":[{\"titleId\":\"1234\",\"presenceText\":\"Halo\","
            + "\"state\":\"Active\",\"isGame\":true,\"isPrimary\":true}]}";

    private void openRich() {
        connection = richConnection();
        connection.start(SESSION);
        listener.onOpen(socket);
        receive("[1,1,0,5,{\"devices\":[]}]");
    }

    @Test
    void richPresence_subscribesBothResources() {
        openRich();

        verify(socket).sendText(RtaFrames.subscribe(1, RtaFrames.presenceResource("123")), true);
        verify(socket).sendText(RtaFrames.subscribe(2, RtaFrames.richPresenceResource("123")), true);
    }

    @Test
    void withoutRichPresence_onlyDevicesIsSubscribed() {
        startAndOpen();

        verify(socket, never()).sendText(org.mockito.ArgumentMatchers.contains("richpresence"), anyBoolean());
    }

    @Test
    void richPresenceAck_storesItsPresence() {
        openRich();

        receive("[1,2,0,6," + HALO_DETAILS + "]");

        assertThat(state.cleanPresence()).contains(List.of(new XboxActiveTitle("1234", "Halo")));
        assertThat(state.origin()).isEqualTo("rta-richpresence");
    }

    @Test
    void richPresenceEvent_storesTitles_withOriginRtaRichpresence() {
        openRich();
        receive("[1,2,0,6,{}]");

        receive("[3,6," + HALO_DETAILS + "]");
        assertThat(state.cleanPresence()).contains(List.of(new XboxActiveTitle("1234", "Halo")));

        receive("[3,6,{\"presenceState\":\"Offline\"}]");
        assertThat(state.cleanPresence()).contains(List.of());
        assertThat(state.origin()).isEqualTo("rta-richpresence");
    }

    @Test
    void richPresenceEventWithoutReadablePresence_onlyMarksDirty() {
        openRich();
        receive("[1,2,0,6," + HALO_DETAILS + "]");

        receive("[3,6,\"Scarlett:true\"]");

        assertThat(state.cleanPresence()).isEmpty();
    }

    @Test
    void richPresenceRefusedStatus3_keepsTheSocket_andResubscribesOnNextDevicesEvent() {
        openRich();

        receive("[1,2,3,\"No data associated with the resource.\"]");
        assertThat(closes).isEmpty();
        assertThat(state.healthy()).isTrue();

        receive("[3,5,\"Scarlett:true\"]");

        verify(socket).sendText(RtaFrames.subscribe(3, RtaFrames.richPresenceResource("123")), true);
        receive("[1,3,0,8," + HALO_DETAILS + "]");
        assertThat(state.cleanPresence()).contains(List.of(new XboxActiveTitle("1234", "Halo")));
    }

    @Test
    void devicesEventStillDirtiesWhileRichPresenceIsSubscribed_soAMissedEndIsReadAgain() {
        openRich();
        receive("[1,2,0,6," + HALO_DETAILS + "]");

        // The console went off and no richpresence event followed: the next detection reads REST again
        receive("[3,5,\"Scarlett:false\"]");
        assertThat(state.cleanPresence()).isEmpty();

        // A later richpresence event is trusted again
        receive("[3,6," + HALO_DETAILS + "]");
        assertThat(state.cleanPresence()).contains(List.of(new XboxActiveTitle("1234", "Halo")));
    }

    @Test
    void richPresenceRefusedOtherStatus_keepsDevicesOnly() {
        openRich();

        receive("[1,2,1,\"The specified resource name is not available through RTA.\"]");
        receive("[3,5,\"Scarlett:true\"]");

        assertThat(closes).isEmpty();
        verify(socket, never()).sendText(RtaFrames.subscribe(3, RtaFrames.richPresenceResource("123")), true);
        assertThat(state.cleanPresence()).isEmpty();
    }

    @Test
    void okAckMakesHealthyAndDirty() {
        startAndOpen();
        long before = state.generation();

        receive("[1,1,0,0,{\"devices\":[]}]");

        assertThat(state.healthy()).isTrue();
        assertThat(state.generation()).isGreaterThan(before);
        assertThat(state.cleanPresence()).isEmpty();
    }

    @Test
    void errorAckStaysUnhealthyAndCloses() {
        startAndOpen();

        receive("[1,1,1,\"The specified resource name is not available through RTA.\"]");

        assertThat(state.healthy()).isFalse();
        assertThat(closes).containsExactly(XboxRtaConnection.CloseCause.ACK_ERROR);
        verify(socket).abort();
    }

    @Test
    void noAckNeverHealthy() {
        startAndOpen();

        pingTick().run();

        assertThat(state.healthy()).isFalse();
        assertThat(closes).containsExactly(XboxRtaConnection.CloseCause.ACK_TIMEOUT);
    }

    @Test
    void eventMarksDirty() {
        startAndOpen();
        receive("[1,1,0,0,{}]");
        storeClean();

        receive("[3,0,\"Scarlett:false\"]");

        assertThat(state.cleanPresence()).isEmpty();
    }

    @Test
    void resyncMarksDirty() {
        startAndOpen();
        receive("[1,1,0,0,{}]");
        storeClean();

        receive("[4]");

        assertThat(state.cleanPresence()).isEmpty();
    }

    @Test
    void pongKeepsTheSocketAlive() {
        long[] now = {0};
        connection.nanoClock = () -> now[0];
        startAndOpen();
        receive("[1,1,0,0,{}]");
        Runnable tick = pingTick();

        now[0] += Duration.ofSeconds(60).toNanos();
        tick.run();
        listener.onPong(socket, ByteBuffer.allocate(0));
        now[0] += Duration.ofSeconds(60).toNanos();
        tick.run();

        assertThat(closes).isEmpty();
        assertThat(state.healthy()).isTrue();
        verify(socket, org.mockito.Mockito.times(2)).sendPing(any());
    }

    @Test
    void missingPongClosesAsIdle() {
        long[] now = {0};
        connection.nanoClock = () -> now[0];
        startAndOpen();
        receive("[1,1,0,0,{}]");
        Runnable tick = pingTick();

        now[0] += Duration.ofSeconds(60).toNanos();
        tick.run();
        now[0] += Duration.ofSeconds(60).toNanos();
        tick.run();

        assertThat(state.healthy()).isFalse();
        assertThat(closes).containsExactly(XboxRtaConnection.CloseCause.IDLE);
    }

    @Test
    void remoteCloseCallsOnClosedOnce() {
        startAndOpen();
        receive("[1,1,0,0,{}]");

        listener.onClose(socket, 1000, "bye");
        listener.onError(socket, new RuntimeException("late"));

        assertThat(state.healthy()).isFalse();
        assertThat(closes).containsExactly(XboxRtaConnection.CloseCause.REMOTE_CLOSE);
    }

    @Test
    void openFailureReportsError() {
        XboxRtaConnection failing = new XboxRtaConnection(state,
            (uri, auth, l) -> CompletableFuture.failedFuture(new RuntimeException("refused")),
            scheduler, Duration.ofSeconds(60), closes::add);

        failing.start(SESSION);

        assertThat(closes).containsExactly(XboxRtaConnection.CloseCause.ERROR);
        assertThat(failing.closed()).isTrue();
    }

    @Test
    void explicitCloseDoesNotReport() {
        startAndOpen();

        connection.close();
        listener.onClose(socket, 1000, "");

        assertThat(closes).isEmpty();
        assertThat(connection.closed()).isTrue();
        assertThat(state.healthy()).isFalse();
    }

    @Test
    void fragmentedFrameIsReassembled() {
        startAndOpen();

        listener.onText(socket, "[1,1,0,", false);
        listener.onText(socket, "0,{}]", true);

        assertThat(state.healthy()).isTrue();
        verify(socket, never()).abort();
    }

    @Test
    void framesGoThroughTheTap() {
        List<String> sent = new ArrayList<>();
        List<String> received = new ArrayList<>();
        XboxRtaConnection.FrameTap tap = new XboxRtaConnection.FrameTap() {
            @Override
            public void sent(String text) {
                sent.add(text);
            }

            @Override
            public void received(String text) {
                received.add(text);
            }
        };
        XboxRtaConnection tapped = new XboxRtaConnection(state, (uri, auth, l) -> {
            listener = l;
            return CompletableFuture.completedFuture(socket);
        }, scheduler, Duration.ofSeconds(60), closes::add, tap);

        tapped.start(SESSION);
        listener.onOpen(socket);
        receive("[1,1,0,0,{}]");
        receive("[3,0,\"Scarlett:true\"]");

        assertThat(sent).containsExactly(RtaFrames.subscribe(1, RtaFrames.presenceResource("123")));
        assertThat(received).containsExactly("[1,1,0,0,{}]", "[3,0,\"Scarlett:true\"]");
        assertThat(String.join("", sent)).doesNotContain("tok");
    }

    @Test
    void catchUpTickDoesNotCloseAsIdle() {
        long[] now = {0};
        connection.nanoClock = () -> now[0];
        startAndOpen();
        receive("[1,1,0,0,{}]");
        Runnable tick = pingTick();

        now[0] = Duration.ofSeconds(60).toNanos();
        tick.run();
        now[0] += Duration.ofSeconds(1).toNanos();
        tick.run();

        assertThat(closes).isEmpty();

        now[0] += Duration.ofSeconds(60).toNanos();
        tick.run();

        assertThat(closes).containsExactly(XboxRtaConnection.CloseCause.IDLE);
    }
}
