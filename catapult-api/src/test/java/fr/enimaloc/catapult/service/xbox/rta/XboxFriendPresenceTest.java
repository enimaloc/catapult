package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.xbox.XboxUserTokenService;
import fr.enimaloc.catapult.site.SiteRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class XboxFriendPresenceTest {

    private final XboxRealtimePresence realtime = mock(XboxRealtimePresence.class);
    private final UserAccountRepository users = mock(UserAccountRepository.class);
    private final XboxUserTokenService tokenService = mock(XboxUserTokenService.class);
    private final SiteRole siteRole = mock(SiteRole.class);
    private final List<XboxFriendConnection> built = new ArrayList<>();
    private final Set<UUID> followed = new HashSet<>();

    private final UserAccount friend = new UserAccount();
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();

    @BeforeEach
    void setup() {
        friend.setId(UUID.randomUUID());
        when(siteRole.isActive()).thenReturn(true);
        when(users.findById(friend.getId())).thenReturn(Optional.of(friend));
        when(tokenService.getToken(friend)).thenReturn(Optional.of(new XboxUserTokenService.XstsSession("t", "h", "999")));
    }

    private XboxFriendPresence presence(String friendAccountId) {
        XboxFriendPresence presence = new XboxFriendPresence(realtime, users, tokenService, siteRole, friendAccountId);
        presence.connectionFactory = (onClosed, tap) -> {
            XboxFriendConnection connection = mock(XboxFriendConnection.class);
            when(connection.followed()).thenAnswer(i -> Set.copyOf(followed));
            org.mockito.Mockito.doAnswer(i -> followed.add(i.getArgument(0))).when(connection).follow(any(), any());
            org.mockito.Mockito.doAnswer(i -> followed.remove(i.getArgument(0))).when(connection).unfollow(any());
            built.add(connection);
            return connection;
        };
        return presence;
    }

    @Test
    void noFriendAccount_opensNothing() {
        when(realtime.membersIn(XboxPresenceVariant.FRIEND)).thenReturn(Map.of(a, "111"));
        XboxFriendPresence presence = presence("");

        presence.reconcile();

        assertThat(presence.configured()).isFalse();
        assertThat(built).isEmpty();
    }

    @Test
    void subscribesEachFriendMember() {
        when(realtime.membersIn(XboxPresenceVariant.FRIEND)).thenReturn(Map.of(a, "111", b, "222"));
        XboxFriendPresence presence = presence(friend.getId().toString());

        presence.reconcile();

        assertThat(built).hasSize(1);
        verify(built.getFirst()).start(any());
        verify(built.getFirst()).follow(a, "111");
        verify(built.getFirst()).follow(b, "222");
    }

    @Test
    void memberLeavingIsUnsubscribed_andNoMemberClosesTheSocket() {
        when(realtime.membersIn(XboxPresenceVariant.FRIEND)).thenReturn(Map.of(a, "111", b, "222"));
        XboxFriendPresence presence = presence(friend.getId().toString());
        presence.reconcile();

        when(realtime.membersIn(XboxPresenceVariant.FRIEND)).thenReturn(Map.of(a, "111"));
        presence.reconcile();
        verify(built.getFirst()).unfollow(b);
        verify(built.getFirst(), never()).unfollow(a);

        when(realtime.membersIn(XboxPresenceVariant.FRIEND)).thenReturn(Map.of());
        presence.reconcile();
        verify(built.getFirst()).close();
    }

    @Test
    void minecraftServiceAccount_opensTheSocketWithItsXboxLiveSession() {
        UUID minecraftAccount = UUID.randomUUID();
        var tokens = mock(fr.enimaloc.catapult.service.minecraft.MinecraftTokenService.class);
        var session = new XboxUserTokenService.XstsSession("mc-live", "h", "777");
        when(tokens.xboxLiveSession(minecraftAccount)).thenReturn(Optional.of(
            new fr.enimaloc.catapult.service.minecraft.MinecraftTokenService.XboxLiveSession(
                session, java.time.Instant.now().plusSeconds(3600))));
        when(realtime.membersIn(XboxPresenceVariant.FRIEND)).thenReturn(Map.of(a, "111"));
        XboxFriendPresence presence = presence("");
        presence.setMinecraftTokens(tokens);
        presence.setFriendMinecraftAccountId(minecraftAccount.toString());

        presence.reconcile();

        assertThat(presence.configured()).isTrue();
        assertThat(built).hasSize(1);
        verify(built.getFirst()).start(session);
        verify(built.getFirst()).follow(a, "111");
        verify(tokenService, never()).getToken(any());
    }

    @Test
    void minecraftServiceAccountWithoutMinecraft_opensNothing() {
        when(realtime.membersIn(XboxPresenceVariant.FRIEND)).thenReturn(Map.of(a, "111"));
        XboxFriendPresence presence = presence("");
        presence.setFriendMinecraftAccountId(UUID.randomUUID().toString());

        presence.reconcile();

        assertThat(built).isEmpty();
    }

    @Test
    void friendFrames_goToTheFollowedMembersDebugLog() {
        when(realtime.membersIn(XboxPresenceVariant.FRIEND)).thenReturn(Map.of(a, "111"));
        XboxFriendConnection.MemberTap[] tap = new XboxFriendConnection.MemberTap[1];
        XboxFriendPresence presence = new XboxFriendPresence(realtime, users, tokenService, siteRole,
            friend.getId().toString());
        presence.connectionFactory = (onClosed, memberTap) -> {
            tap[0] = memberTap;
            return mock(XboxFriendConnection.class);
        };

        presence.reconcile();
        tap[0].frame(Set.of(a), true, "[1,1,\"uri\"]");
        tap[0].frame(Set.of(a, b), false, "[4]");
        tap[0].closed(Set.of(a), XboxFriendConnection.CloseCause.IDLE);

        verify(realtime).recordFriendFrame(a, true, "[1,1,\"uri\"]");
        verify(realtime).recordFriendFrame(a, false, "[4]");
        verify(realtime).recordFriendFrame(b, false, "[4]");
        verify(realtime).recordFriendClose(a, XboxFriendConnection.CloseCause.IDLE);
    }
}
