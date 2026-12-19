package fr.enimaloc.catapult.service.stream.external;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.event.ChannelRaidedInEvent;
import fr.enimaloc.catapult.repository.account.UserAccountRepository;
import fr.enimaloc.catapult.service.notification.TwitchatEventDispatcher;
import fr.enimaloc.catapult.service.premium.PremiumService;
import fr.enimaloc.catapult.service.premium.PremiumUiGate;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import fr.enimaloc.catapult.site.SiteRole;
import fr.enimaloc.catapult.service.notification.ChannelEventPublisher;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ExternalRaidRecapListenerTest {

    private static final Instant RAID = Instant.parse("2026-12-19T21:00:00Z");

    private final UserAccountRepository accounts = mock(UserAccountRepository.class);
    private final ExternalTimelineService timeline = mock(ExternalTimelineService.class);
    private final TwitchatEventDispatcher dispatcher = mock(TwitchatEventDispatcher.class);
    private final PremiumService premium = mock(PremiumService.class);
    private final PremiumUiGate premiumUiGate = mock(PremiumUiGate.class);
    private final SiteRole siteRole = mock(SiteRole.class);
    private final ChannelEventPublisher channelEvents = mock(ChannelEventPublisher.class);
    private final ExternalRaidRecapListener listener =
            new ExternalRaidRecapListener(accounts, timeline, dispatcher, premium, premiumUiGate, siteRole,
                    channelEvents);

    private UserAccount target;
    private final SessionRecap recap = new SessionRecap(List.of(), Duration.ofHours(1));

    @BeforeEach
    void setUp() {
        when(siteRole.isActive()).thenReturn(true);
        target = new UserAccount();
        target.setId(UUID.randomUUID());
        target.setTwitchUsername("TargetB");
        when(accounts.findByTwitchId("raider-id")).thenReturn(Optional.empty());
        when(timeline.recap(eq("raider-id"), anyBoolean(), any())).thenReturn(Optional.of(recap));
    }

    private ChannelRaidedInEvent raid() {
        return new ChannelRaidedInEvent(this, target, "raider-id", "raidera", "RaiderA", RAID);
    }

    @Test
    void premiumMemberGetsFullRecapAndWatches() {
        when(premium.isPremium(target)).thenReturn(true);

        listener.onRaid(raid());

        verify(timeline).watch("raider-id", "raidera", "RaiderA", RAID);
        verify(timeline).recap("raider-id", true, RAID);
        verify(dispatcher).onRaidedByExternal(target, "RaiderA", recap, "");
        verify(channelEvents).raidRecapReceived(target.getId(), "RaiderA", true, recap, false);
    }

    @Test
    void theDockGetsTheRecapEvenWhenTwitchatFails() {
        when(premium.isPremium(target)).thenReturn(true);
        org.mockito.Mockito.doThrow(new IllegalStateException("twitchat down"))
                .when(dispatcher).onRaidedByExternal(any(), any(), any(), any());

        listener.onRaid(raid());

        verify(channelEvents).raidRecapReceived(target.getId(), "RaiderA", true, recap, false);
    }

    @Test
    void freeMemberGetsPreviewWithoutWatching() {
        when(premium.isPremium(target)).thenReturn(false);
        when(premiumUiGate.isRolledOutFor(target)).thenReturn(true);

        listener.onRaid(raid());

        verify(timeline, never()).watch(anyString(), anyString(), anyString(), any());
        verify(timeline).recap("raider-id", false, RAID);
        verify(dispatcher).onRaidedByExternal(target, "RaiderA", recap, ExternalRaidRecapListener.PREMIUM_HINT);
        verify(channelEvents).raidRecapReceived(target.getId(), "RaiderA", true, recap, true);
    }

    @Test
    void freeMemberWithClosedPremiumUiGetsNoHint() {
        when(premium.isPremium(target)).thenReturn(false);
        when(premiumUiGate.isRolledOutFor(target)).thenReturn(false);

        listener.onRaid(raid());

        verify(dispatcher).onRaidedByExternal(target, "RaiderA", recap, "");
        verify(channelEvents).raidRecapReceived(target.getId(), "RaiderA", true, recap, false);
    }

    @Test
    void blankDisplayNameFallsBackToLogin() {
        when(premium.isPremium(target)).thenReturn(true);

        listener.onRaid(new ChannelRaidedInEvent(this, target, "raider-id", "raidera", " ", RAID));

        verify(dispatcher).onRaidedByExternal(target, "raidera", recap, "");
    }

    @Test
    void raiderWhoIsAMemberIsIgnored() {
        when(accounts.findByTwitchId("raider-id")).thenReturn(Optional.of(new UserAccount()));

        listener.onRaid(raid());

        verifyNoInteractions(timeline, dispatcher);
    }

    @Test
    void emptyRecapSendsNothing() {
        when(premium.isPremium(target)).thenReturn(true);
        when(timeline.recap(eq("raider-id"), anyBoolean(), any())).thenReturn(Optional.empty());

        listener.onRaid(raid());

        verifyNoInteractions(dispatcher, channelEvents);
    }

    @Test
    void inactiveSiteDoesNothing() {
        when(siteRole.isActive()).thenReturn(false);

        listener.onRaid(raid());

        verifyNoInteractions(timeline, dispatcher, accounts, channelEvents);
    }

    @Test
    void missingRaiderIdDoesNothing() {
        listener.onRaid(new ChannelRaidedInEvent(this, target, " ", "raidera", "RaiderA", RAID));

        verifyNoInteractions(timeline, dispatcher);
    }

    @Test
    void failureIsSwallowed() {
        when(premium.isPremium(target)).thenThrow(new IllegalStateException("boom"));

        assertThatNoException().isThrownBy(() -> listener.onRaid(raid()));
        verifyNoInteractions(dispatcher);
    }
}
