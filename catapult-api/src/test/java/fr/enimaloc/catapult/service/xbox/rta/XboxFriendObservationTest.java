package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class XboxFriendObservationTest {

    private static final XboxUserTokenService.XstsSession FRIEND = new XboxUserTokenService.XstsSession("t", "h", "999");

    private final XboxFriendPresence friends = mock(XboxFriendPresence.class);
    private final XboxRealtimePresence realtime = mock(XboxRealtimePresence.class);
    private final List<XboxFriendConnection> built = new ArrayList<>();
    private final List<Function<UUID, Optional<XboxPresenceState>>> lookups = new ArrayList<>();
    private final List<XboxFriendConnection.MemberTap> taps = new ArrayList<>();
    private final List<Consumer<XboxFriendConnection.CloseCause>> closers = new ArrayList<>();
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();
    private XboxFriendObservation observation;

    @BeforeEach
    void setUp() {
        when(friends.friendSession()).thenReturn(Optional.of(new XboxFriendPresence.FriendSession(FRIEND, Optional.empty())));
        observation = new XboxFriendObservation(friends, realtime);
        observation.connectionFactory = (onClosed, tap, states) -> {
            XboxFriendConnection connection = mock(XboxFriendConnection.class);
            built.add(connection);
            closers.add(onClosed);
            taps.add(tap);
            lookups.add(states);
            return connection;
        };
    }

    @Test
    void theFirstMemberOpensTheObservationSocket_theOthersShareIt() {
        XboxPresenceState stateA = new XboxPresenceState();
        observation.follow(a, "111", stateA);
        observation.follow(b, "222", new XboxPresenceState());

        assertThat(built).hasSize(1);
        verify(built.getFirst()).start(FRIEND);
        verify(built.getFirst()).follow(a, "111");
        verify(built.getFirst()).follow(b, "222");
        // the socket feeds the observation's state, never the member's own
        assertThat(lookups.getFirst().apply(a)).containsSame(stateA);
        verify(realtime, never()).stateFor(any());
    }

    @Test
    void theLastMemberLeaving_closesTheSocket() {
        observation.follow(a, "111", new XboxPresenceState());
        observation.follow(b, "222", new XboxPresenceState());

        observation.unfollow(a);
        verify(built.getFirst()).unfollow(a);
        verify(built.getFirst(), never()).close();

        observation.unfollow(b);
        verify(built.getFirst()).close();
        assertThat(lookups.getFirst().apply(b)).isEmpty();
    }

    @Test
    void withoutFriendSession_nothingOpens_andTheStateStaysUnhealthy() {
        when(friends.friendSession()).thenReturn(Optional.empty());
        XboxPresenceState state = new XboxPresenceState();

        observation.follow(a, "111", state);

        assertThat(built).isEmpty();
        assertThat(state.healthy()).isFalse();
    }

    @Test
    void aClosedSocketIsOpenedAgainAtTheReconcile_withEveryMember() {
        observation.follow(a, "111", new XboxPresenceState());
        when(built.getFirst().closed()).thenReturn(true);
        closers.getFirst().accept(XboxFriendConnection.CloseCause.ERROR);

        observation.reconcile();

        assertThat(built).hasSize(2);
        verify(built.get(1)).follow(a, "111");
    }

    @Test
    void framesGoToTheMembersDebugLogAsTheFriendObservation() {
        observation.follow(a, "111", new XboxPresenceState());

        taps.getFirst().frame(Set.of(a), true, "[1,1,\"x\"]");

        verify(realtime).recordObservedFrame(a, "friend", true, "[1,1,\"x\"]");

        taps.getFirst().closed(Set.of(a), XboxFriendConnection.CloseCause.IDLE);
        verify(realtime).recordObservedClose(a, "friend", "IDLE");
    }
}
