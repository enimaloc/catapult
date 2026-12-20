package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxActiveTitle;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class XboxFriendConnectionTest {

    private static final XboxUserTokenService.XstsSession FRIEND = new XboxUserTokenService.XstsSession("tok", "hash", "999");
    private static final String HALO_DETAILS =
        "{\"presenceState\":\"Online\",\"presenceDetails\":[{\"titleId\":\"1234\",\"presenceText\":\"Halo\","
            + "\"state\":\"Active\",\"isGame\":true,\"isPrimary\":true}]}";

    private final WebSocket socket = mock(WebSocket.class);
    private final ScheduledExecutorService scheduler = mock(ScheduledExecutorService.class);
    private final Map<UUID, XboxPresenceState> states = new HashMap<>();
    private final List<XboxFriendConnection.CloseCause> closes = new ArrayList<>();
    /** What the member tap heard: who, sent or received, the frame (or the close cause). */
    private final List<String> heard = new ArrayList<>();
    private WebSocket.Listener listener;
    private String authorization;
    private XboxFriendConnection connection;

    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();

    @BeforeEach
    void setup() {
        when(socket.sendText(any(), anyBoolean())).thenReturn(CompletableFuture.completedFuture(socket));
        doReturn(mock(java.util.concurrent.ScheduledFuture.class))
            .when(scheduler).scheduleAtFixedRate(any(), anyLong(), anyLong(), any());
        states.put(a, healthy());
        states.put(b, healthy());
        connection = new XboxFriendConnection((uri, auth, l) -> {
            authorization = auth;
            listener = l;
            return CompletableFuture.completedFuture(socket);
        }, scheduler, Duration.ofSeconds(60), closes::add, new XboxFriendConnection.MemberTap() {
            @Override
            public void frame(Set<UUID> members, boolean sent, String text) {
                heard.add(names(members) + (sent ? " > " : " < ") + text);
            }

            @Override
            public void closed(Set<UUID> members, XboxFriendConnection.CloseCause cause) {
                heard.add(names(members) + " closed " + cause);
            }
        },
            id -> Optional.ofNullable(states.get(id)), Set.of());
        connection.start(FRIEND);
        listener.onOpen(socket);
    }

    private static XboxPresenceState healthy() {
        XboxPresenceState state = new XboxPresenceState();
        state.markHealthy();
        return state;
    }

    private String names(Set<UUID> members) {
        return members.stream().map(id -> id.equals(a) ? "a" : id.equals(b) ? "b" : "?").sorted()
            .collect(java.util.stream.Collectors.joining(","));
    }

    private void receive(String text) {
        listener.onText(socket, text, true);
    }

    @Test
    void opensWithTheFriendAccountsToken_andSubscribesEachFollowedMember() {
        connection.follow(a, "111");
        connection.follow(b, "222");

        assertThat(authorization).isEqualTo("XBL3.0 x=hash;tok");
        verify(socket).sendText(RtaFrames.subscribe(1, RtaFrames.richPresenceResource("111")), true);
        verify(socket).sendText(RtaFrames.subscribe(2, RtaFrames.richPresenceResource("222")), true);
        assertThat(connection.followed()).containsExactlyInAnyOrder(a, b);
    }

    @Test
    void routesEventsBySubscription_withOriginRtaFriend() {
        connection.follow(a, "111");
        connection.follow(b, "222");
        receive("[1,1,0,40,{}]");
        receive("[1,2,0,41," + HALO_DETAILS + "]");

        receive("[3,40," + HALO_DETAILS + "]");
        receive("[3,41,{\"presenceState\":\"Offline\"}]");

        assertThat(states.get(a).cleanPresence()).contains(List.of(new XboxActiveTitle("1234", "Halo")));
        assertThat(states.get(a).origin()).isEqualTo("rta-friend");
        assertThat(states.get(b).cleanPresence()).contains(List.of());
    }

    @Test
    void unfollowUnsubscribes() {
        connection.follow(a, "111");
        receive("[1,1,0,40,{}]");

        connection.unfollow(a);

        verify(socket).sendText("[2,2,40]", true);
        assertThat(connection.followed()).isEmpty();
        receive("[3,40," + HALO_DETAILS + "]");
        assertThat(states.get(a).origin()).isEqualTo("rest");
    }

    @Test
    void refusedSubscriptionLeavesThatMemberOnDevices() {
        connection.follow(a, "111");

        receive("[1,1,1,\"Not a friend.\"]");

        assertThat(closes).isEmpty();
        assertThat(states.get(a).origin()).isEqualTo("rest");
        assertThat(connection.followed()).contains(a);
    }

    @Test
    void noDataYetReleasesTheMember_soTheNextReconcileFollowsThemAgain() {
        connection.follow(a, "111");

        receive("[1,1,3,\"No resource data.\"]");

        assertThat(closes).isEmpty();
        assertThat(connection.followed()).doesNotContain(a);
        connection.follow(a, "111");
        verify(socket).sendText(RtaFrames.subscribe(2, RtaFrames.richPresenceResource("111")), true);
    }

    @Test
    void memberTap_hearsEachFrameWithTheMemberItConcerns() {
        connection.follow(a, "111");
        connection.follow(b, "222");
        receive("[1,1,0,40,{}]");
        receive("[1,2,0,41,{}]");
        receive("[3,41,{\"presenceState\":\"Offline\"}]");
        receive("[4]");
        connection.unfollow(a);

        assertThat(heard).containsExactly(
            "a > " + RtaFrames.subscribe(1, RtaFrames.richPresenceResource("111")),
            "b > " + RtaFrames.subscribe(2, RtaFrames.richPresenceResource("222")),
            "a < [1,1,0,40,{}]",
            "b < [1,2,0,41,{}]",
            "b < [3,41,{\"presenceState\":\"Offline\"}]",
            "a,b < [4]",
            "a > [2,3,40]");
    }

    @Test
    void memberTap_hearsTheSocketCloseForEveryFollowedMember() {
        connection.follow(a, "111");
        connection.follow(b, "222");
        heard.clear();

        listener.onClose(socket, 1000, "bye");

        assertThat(heard).containsExactly("a,b closed REMOTE_CLOSE");
    }
}
