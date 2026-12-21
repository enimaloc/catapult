package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.experiment.ExperimentObservationSample;
import fr.enimaloc.catapult.domain.account.OAuthToken;
import fr.enimaloc.catapult.repository.account.OAuthTokenRepository;
import fr.enimaloc.catapult.service.experiment.observation.ObservationSink;
import fr.enimaloc.catapult.service.experiment.observation.ObservedVariant;
import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class XboxPresenceObservationTest {

    private static final Instant T0 = Instant.parse("2026-12-21T10:00:00Z");
    private static final XboxUserTokenService.XstsSession SESSION =
            new XboxUserTokenService.XstsSession("xsts", "hash", "2535400000000001");
    private static final XboxActiveTitle HALO = new XboxActiveTitle("1234", "Halo Infinite");

    private final XboxRealtimePresence realtime = mock(XboxRealtimePresence.class);
    private final XboxUserTokenService tokens = mock(XboxUserTokenService.class);
    private final XboxPresenceReader reader = mock(XboxPresenceReader.class);
    private final XboxFriendObservation friend = mock(XboxFriendObservation.class);
    private final OAuthTokenRepository oauth = mock(OAuthTokenRepository.class);
    private final UserAccount member = new UserAccount();
    private final List<XboxRtaConnection> sockets = new ArrayList<>();
    private final List<XboxPresenceState> socketStates = new ArrayList<>();
    private final Map<String, List<String>> samples = new java.util.HashMap<>();
    private final Map<String, List<String>> suspensions = new java.util.HashMap<>();
    private XboxPresenceObservation observation;
    private final MutableClock clock = new MutableClock(T0);

    /** A clock the tests move by hand. */
    static final class MutableClock extends Clock {
        private Instant now;
        MutableClock(Instant now) { this.now = now; }
        void advance(java.time.Duration by) { now = now.plus(by); }
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @BeforeEach
    void setUp() {
        member.setId(UUID.randomUUID());
        when(tokens.getToken(member)).thenReturn(Optional.of(SESSION));
        when(oauth.findByUserAndProvider(member, OAuthToken.Provider.XBOX)).thenReturn(Optional.of(new OAuthToken()));
        when(realtime.friendAccountConfigured()).thenReturn(true);
        when(realtime.observationConnection(any(), any(), any(), anyBoolean())).thenAnswer(i -> {
            XboxRtaConnection socket = mock(XboxRtaConnection.class);
            sockets.add(socket);
            socketStates.add(i.getArgument(0));
            return socket;
        });
        observation = new XboxPresenceObservation(realtime, tokens, reader, friend, oauth, clock);
    }

    private ObservationSink sink(String variant) {
        return new ObservationSink() {
            @Override public void sample(String payloadJson) {
                samples.computeIfAbsent(variant, v -> new ArrayList<>()).add(payloadJson);
            }
            @Override public void suspend(String reason) {
                suspensions.computeIfAbsent(variant, v -> new ArrayList<>()).add(reason);
            }
        };
    }

    private void start(String variant, boolean effective) {
        observation.start(member, new ObservedVariant(variant, effective), sink(variant));
    }

    @Test
    void observedStatesAreNeverReadByDetection() {
        start("enabled", true);
        start("richpresence", false);

        // each variant has a state of its own, none of them the member's
        assertThat(socketStates).hasSize(2).doesNotHaveDuplicates();
        verify(realtime, never()).stateFor(any());
        verify(realtime).observationConnection(eq(socketStates.get(0)), any(), any(), eq(false));
        verify(realtime).observationConnection(eq(socketStates.get(1)), any(), any(), eq(true));
        verify(sockets.get(0)).start(SESSION);
    }

    @Test
    void samplesEveryVariantWithItsSource() {
        when(reader.read(member, SESSION, XboxPresenceVariant.CONTROL))
                .thenReturn(new XboxPresenceReader.Read.Titles(List.of(HALO)));
        when(reader.read(member, SESSION, XboxPresenceVariant.DEVICES))
                .thenReturn(new XboxPresenceReader.Read.Titles(List.of(HALO)));
        start("control", false);
        start("enabled", true);

        observation.sampleAll();
        // the socket subscribed: what was read is trusted until a change
        socketStates.getFirst().markHealthy();
        socketStates.getFirst().storeIfUnchanged(socketStates.getFirst().generation(), List.of(HALO));
        observation.sampleAll();

        assertThat(samples.get("control")).containsExactly(
                "{\"titleIds\":[\"1234\"],\"source\":\"rest-no-rta\",\"available\":true}",
                "{\"titleIds\":[\"1234\"],\"source\":\"rest-no-rta\",\"available\":true}");
        assertThat(samples.get("enabled")).containsExactly(
                "{\"titleIds\":[\"1234\"],\"source\":\"rest-no-rta\",\"available\":true}",
                "{\"titleIds\":[\"1234\"],\"source\":\"rta-cache\",\"available\":true}");
        verify(reader, times(1)).read(member, SESSION, XboxPresenceVariant.DEVICES);
    }

    @Test
    void aRichPresenceEventIsSampledAsItsOrigin() {
        start("richpresence", false);
        socketStates.getFirst().markHealthy();
        socketStates.getFirst().storeRealtime(List.of(), "rta-richpresence");

        observation.sampleAll();

        assertThat(samples.get("richpresence"))
                .containsExactly("{\"titleIds\":[],\"source\":\"rta-richpresence\",\"available\":true}");
        verifyNoInteractions(reader);
    }

    @Test
    void peoplehubReadsThroughPeoplehub() {
        when(reader.read(member, SESSION, XboxPresenceVariant.PEOPLEHUB))
                .thenReturn(new XboxPresenceReader.Read.Titles(List.of()));
        start("peoplehub", false);

        observation.sampleAll();

        assertThat(samples.get("peoplehub"))
                .containsExactly("{\"titleIds\":[],\"source\":\"rest-peoplehub-no-rta\",\"available\":true}");
    }

    @Test
    void friendFollowsTheMemberOnTheObservationFriendSocket() {
        start("friend", false);

        verify(friend).follow(member.getId(), SESSION.xuid(), socketStates.getFirst());

        observation.stop(member.getId(), "friend");
        verify(friend).unfollow(member.getId());
        verify(sockets.getFirst()).close();
    }

    @Test
    void stopEndsTheSampling() {
        when(reader.read(any(), any(), any())).thenReturn(new XboxPresenceReader.Read.Titles(List.of()));
        start("control", false);

        observation.stop(member.getId(), "control");
        observation.sampleAll();

        assertThat(samples).doesNotContainKey("control");
    }

    @Test
    void rateLimit_suspends() {
        when(reader.read(member, SESSION, XboxPresenceVariant.CONTROL)).thenReturn(new XboxPresenceReader.Read.RateLimited());
        when(reader.read(member, SESSION, XboxPresenceVariant.PEOPLEHUB)).thenReturn(new XboxPresenceReader.Read.Refused());
        when(reader.read(member, SESSION, XboxPresenceVariant.DEVICES)).thenReturn(new XboxPresenceReader.Read.Unavailable());
        start("control", false);
        start("peoplehub", false);
        start("enabled", false);

        observation.sampleAll();

        assertThat(suspensions.get("control")).containsExactly("xbox.rate-limited");
        assertThat(suspensions.get("peoplehub")).containsExactly("xbox.auth");
        assertThat(suspensions).doesNotContainKey("enabled");
        assertThat(samples.get("control"))
                .containsExactly("{\"titleIds\":[],\"source\":\"unavailable\",\"available\":false}");
        assertThat(samples.get("enabled"))
                .containsExactly("{\"titleIds\":[],\"source\":\"unavailable\",\"available\":false}");
    }

    @Test
    void theEffectiveVariantAsksToBeSuspendedToo() {
        when(reader.read(any(), any(), any())).thenReturn(new XboxPresenceReader.Read.RateLimited());
        start("control", true);

        observation.sampleAll();

        // its sink suspends the whole observation of the member: the shadow must not cost the live its calls
        assertThat(suspensions.get("control")).containsExactly("xbox.rate-limited");
        assertThat(samples.get("control")).hasSize(1);
    }

    @Test
    void aClosedSocketIsNotOpenedAgainBeforeItsBackoff() {
        when(reader.read(any(), any(), any())).thenReturn(new XboxPresenceReader.Read.Titles(List.of()));
        ArgumentCaptor<Consumer<XboxRtaConnection.CloseCause>> onClosed = ArgumentCaptor.forClass(Consumer.class);
        start("enabled", false);
        verify(realtime).observationConnection(any(), onClosed.capture(), any(), anyBoolean());
        when(sockets.getFirst().closed()).thenReturn(true);
        onClosed.getValue().accept(XboxRtaConnection.CloseCause.ERROR);

        observation.sampleAll();
        clock.advance(java.time.Duration.ofSeconds(29));
        observation.sampleAll();
        assertThat(sockets).hasSize(1);

        clock.advance(java.time.Duration.ofSeconds(1));
        observation.sampleAll();
        assertThat(sockets).hasSize(2);
    }

    @Test
    void repeatedSocketRefusals_suspend() {
        when(reader.read(any(), any(), any())).thenReturn(new XboxPresenceReader.Read.Titles(List.of()));
        start("richpresence", false);
        for (int i = 0; i < 3; i++) {
            ArgumentCaptor<Consumer<XboxRtaConnection.CloseCause>> onClosed = ArgumentCaptor.forClass(Consumer.class);
            verify(realtime, times(i + 1)).observationConnection(any(), onClosed.capture(), any(), anyBoolean());
            when(sockets.get(i).closed()).thenReturn(true);
            onClosed.getAllValues().get(i).accept(XboxRtaConnection.CloseCause.ACK_ERROR);
            clock.advance(java.time.Duration.ofMinutes(15));
            observation.sampleAll();
        }

        assertThat(suspensions.get("richpresence")).containsExactly("xbox.rta-refused");
    }

    @Test
    void aSampleDuringTheStart_opensASingleSocket() {
        when(reader.read(any(), any(), any())).thenReturn(new XboxPresenceReader.Read.Titles(List.of()));
        // the sampler ticks while start is opening the socket
        doAnswer(i -> {
            XboxRtaConnection socket = mock(XboxRtaConnection.class);
            sockets.add(socket);
            if (sockets.size() == 1) observation.sampleAll();
            return socket;
        }).when(realtime).observationConnection(any(), any(), any(), anyBoolean());

        start("enabled", false);

        assertThat(sockets).hasSize(1);
    }

    @Test
    void friendWithoutAccount_isRefused() {
        when(realtime.friendAccountConfigured()).thenReturn(false);

        assertThat(observation.validate(member, "friend")).contains("observation.refused.xbox.no-friend-account");
        assertThat(observation.validate(member, "peoplehub")).isEmpty();
    }

    @Test
    void aMemberWithoutXboxLink_isRefused() {
        when(oauth.findByUserAndProvider(member, OAuthToken.Provider.XBOX)).thenReturn(Optional.empty());

        assertThat(observation.validate(member, "peoplehub")).contains("observation.refused.xbox.no-link");
    }

    @Test
    void aClosedSocketIsOpenedAgainOnALaterSample() {
        when(reader.read(any(), any(), any())).thenReturn(new XboxPresenceReader.Read.Titles(List.of()));
        ArgumentCaptor<Consumer<XboxRtaConnection.CloseCause>> onClosed = ArgumentCaptor.forClass(Consumer.class);
        start("enabled", false);
        verify(realtime).observationConnection(any(), onClosed.capture(), any(), anyBoolean());
        when(sockets.getFirst().closed()).thenReturn(true);
        onClosed.getValue().accept(XboxRtaConnection.CloseCause.ERROR);
        clock.advance(java.time.Duration.ofSeconds(30));

        observation.sampleAll();

        assertThat(sockets).hasSize(2);
        verify(sockets.get(1)).start(SESSION);
    }

    private static ExperimentObservationSample sample(String variant, int seconds, String... titleIds) {
        ExperimentObservationSample s = new ExperimentObservationSample();
        s.setVariantKey(variant);
        s.setAt(T0.plusSeconds(seconds));
        s.setPayload("{\"titleIds\":[" + String.join(",", java.util.Arrays.stream(titleIds)
                .map(id -> "\"" + id + "\"").toList()) + "],\"source\":\"rest\",\"available\":true}");
        return s;
    }

    @Test
    void compareUsesTheFirstDetectionAsReference() {
        List<ExperimentObservationSample> read = List.of(
                sample("enabled", 0), sample("friend", 0),
                sample("friend", 10, "1234"), sample("enabled", 10),
                sample("friend", 20, "1234"), sample("enabled", 20, "1234"),
                sample("friend", 30), sample("enabled", 30, "1234"),
                sample("friend", 40), sample("enabled", 40));

        Map<String, Map<String, Double>> values = observation.compare(read);

        assertThat(values.get("friend")).containsEntry("start-lag", 0.0).containsEntry("end-lag", 0.0);
        assertThat(values.get("enabled")).containsEntry("start-lag", 10.0).containsEntry("end-lag", 10.0)
                .containsEntry("overhang", 10.0).containsEntry("flaps", 0.0).containsEntry("unavailable", 0.0);
    }

    @Test
    void compareCountsTheUnavailablePasses() {
        ExperimentObservationSample down = sample("control", 0);
        down.setPayload("{\"titleIds\":[],\"source\":\"unavailable\",\"available\":false}");

        Map<String, Map<String, Double>> values = observation.compare(List.of(down, sample("control", 10)));

        assertThat(values.get("control")).containsEntry("unavailable", 1.0).doesNotContainKey("start-lag");
    }

    @Test
    void definesTheXboxMetrics() {
        assertThat(observation.experimentKey()).isEqualTo(XboxRealtimeGate.EXPERIMENT_KEY);
        assertThat(observation.metrics()).extracting(m -> m.key())
                .containsExactly("start-lag", "end-lag", "flaps", "overhang", "unavailable");
        assertThat(observation.metrics()).allMatch(m -> m.lowerIsBetter());
    }
}
