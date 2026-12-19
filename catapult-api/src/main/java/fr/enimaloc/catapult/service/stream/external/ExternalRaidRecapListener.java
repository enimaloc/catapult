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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * When a channel outside Catapult raids a member, tells the member in Twitchat what the raider streamed (RAIDED_BY_EXTERNAL).
 * Premium members get the full recap and the raider is watched for the following raids; free members get a
 * single-line preview, with a premium hint when premium is visible to them. A raider who is a member is left to
 * {@code RaidRecapListener}. Only the active site sends; a failure is logged, never thrown to the EventSub thread.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExternalRaidRecapListener {

    static final String PREMIUM_HINT = "Historique complet avec Catapult Premium.";

    private final UserAccountRepository accounts;
    private final ExternalTimelineService timeline;
    private final TwitchatEventDispatcher dispatcher;
    private final PremiumService premiumService;
    private final PremiumUiGate premiumUiGate;
    private final SiteRole siteRole;
    private final ChannelEventPublisher channelEvents;

    /** After the other raid listeners: the recap is only a courtesy. */
    @EventListener
    @Order(Ordered.LOWEST_PRECEDENCE)
    public void onRaid(ChannelRaidedInEvent event) {
        if (!siteRole.isActive()) {
            return;
        }
        UserAccount target = event.getUser();
        try {
            String raiderId = event.getFromBroadcasterId();
            if (raiderId == null || raiderId.isBlank() || accounts.findByTwitchId(raiderId).isPresent()) {
                return;
            }
            String name = isBlank(event.getFromBroadcasterName())
                    ? event.getFromBroadcasterLogin() : event.getFromBroadcasterName();
            boolean premium = premiumService.isPremium(target);
            if (premium) {
                timeline.watch(raiderId, event.getFromBroadcasterLogin(), name, event.getOccurredAt());
            }
            Optional<SessionRecap> recap = timeline.recap(raiderId, premium, event.getOccurredAt());
            if (recap.isEmpty()) {
                return;
            }
            String hint = !premium && premiumUiGate.isRolledOutFor(target) ? PREMIUM_HINT : "";
            // The dock first: it stands in for Twitchat, so a failure of the Twitchat dispatch must not cost it
            channelEvents.raidRecapReceived(target.getId(), name, true, recap.get(), !hint.isEmpty());
            dispatcher.onRaidedByExternal(target, name, recap.get(), hint);
        } catch (RuntimeException e) {
            log.warn("Could not send the recap of the external raider {} to user {}", event.getFromBroadcasterId(),
                    target.getId(), e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
