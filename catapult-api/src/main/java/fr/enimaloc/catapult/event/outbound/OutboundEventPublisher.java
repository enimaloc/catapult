package fr.enimaloc.catapult.event.outbound;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.twitch.TwitchCategoryCache;
import fr.enimaloc.catapult.event.NoGameDetectedEvent;
import fr.enimaloc.catapult.repository.twitch.TwitchCategoryCacheRepository;
import fr.enimaloc.catapult.service.gameevents.ProviderKey;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;

/**
 * Publishes the {@link OutboundEvent}s, one method per event. The games are completed from the Twitch category cache
 * only (IGDB id, box art): never a network call on the paths that emit them.
 */
@Component
public class OutboundEventPublisher {

    /** The size the box art is asked in, Twitch's own for a category. */
    private static final String COVER_SIZE = "285x380";

    private final ApplicationEventPublisher events;
    private final TwitchCategoryCacheRepository categories;
    private final Clock clock;

    @Autowired
    public OutboundEventPublisher(ApplicationEventPublisher events, TwitchCategoryCacheRepository categories) {
        this(events, categories, Clock.systemUTC());
    }

    OutboundEventPublisher(ApplicationEventPublisher events, TwitchCategoryCacheRepository categories, Clock clock) {
        this.events = events;
        this.categories = categories;
        this.clock = clock;
    }

    public void categoryChangedByCatapult(UserAccount user, String newId, String newName, String previousId,
                                          String previousName) {
        publish(user, OutboundEventType.CATEGORY_CHANGED_BY_CATAPULT,
                new OutboundData.CategoryChange(game(newId, newName), game(previousId, previousName)));
    }

    public void categoryChangedManually(UserAccount user, String newId, String newName, String previousName) {
        publish(user, OutboundEventType.CATEGORY_CHANGED_MANUALLY,
                new OutboundData.CategoryChange(game(newId, newName), game(null, previousName)));
    }

    public void streamStarted(UserAccount user) {
        publish(user, OutboundEventType.STREAM_STARTED, new OutboundData.None());
    }

    public void botToggled(UserAccount user, boolean enabled) {
        publish(user, enabled ? OutboundEventType.BOT_ENABLED : OutboundEventType.BOT_DISABLED, new OutboundData.None());
    }

    public void raidedByMember(UserAccount target, String raiderLogin, String raiderDisplayName, SessionRecap recap) {
        publish(target, OutboundEventType.RAIDED_BY_MEMBER, new OutboundData.Raid(raiderLogin, raiderDisplayName, recap));
    }

    public void achievementUnlocked(UserAccount user, String twitchGameId, String gameName, String provider,
                                    OutboundData.AchievementInfo achievement, Targets targets) {
        publish(user, OutboundEventType.ACHIEVEMENT_UNLOCKED,
                new OutboundData.AchievementUnlocked(game(twitchGameId, gameName), provider, achievement), targets);
    }

    public void statChanged(UserAccount user, String twitchGameId, String gameName, String provider,
                            OutboundData.StatDelta stat, Targets targets) {
        publish(user, OutboundEventType.STATS_CHANGED,
                new OutboundData.StatChanged(game(twitchGameId, gameName), provider, stat), targets);
    }

    public void thresholdCrossed(UserAccount user, String twitchGameId, String gameName, String provider,
                                 OutboundData.StatDelta stat, BigDecimal threshold, boolean up,
                                 Targets targets) {
        publish(user, OutboundEventType.STATS_THRESHOLD_CROSSED, new OutboundData.ThresholdCrossed(
                game(twitchGameId, gameName), provider, stat, threshold, up ? "up" : "down"), targets);
    }

    public void matchEnded(UserAccount user, String twitchGameId, String gameName, String provider,
                           OutboundData.MatchInfo match, Targets targets) {
        publish(user, OutboundEventType.MATCH_ENDED, new OutboundData.MatchEnded(game(twitchGameId, gameName), provider,
                match.matchId(), match.result(), match.endedAt(), match.durationSeconds(), match.summary(),
                match.detail()), targets);
    }

    /** A live event of the game played; {@code type} must be a live type. */
    public void liveEvent(UserAccount user, String twitchGameId, String gameName, OutboundEventType type, String summary,
                          Map<String, Object> detail, Targets targets) {
        if (!type.live()) {
            throw new IllegalArgumentException("Not a live event type: " + type);
        }
        publish(user, type, new OutboundData.LiveGameEvent(game(twitchGameId, gameName), ProviderKey.GSI.wire(), summary,
                detail), targets);
    }

    @EventListener
    public void onNoGameDetected(NoGameDetectedEvent event) {
        publish(event.getUser(), OutboundEventType.NO_GAME_DETECTED, new OutboundData.None());
    }

    private void publish(UserAccount user, OutboundEventType type, OutboundData data) {
        publish(user, type, data, null);
    }

    private void publish(UserAccount user, OutboundEventType type, OutboundData data, Targets targets) {
        events.publishEvent(new OutboundEvent(user, type, clock.instant(), data, targets));
    }

    /** Null when neither an id nor a name is known. */
    private OutboundData.GameRef game(String twitchId, String name) {
        if (twitchId == null && name == null) {
            return null;
        }
        Optional<TwitchCategoryCache> cached = twitchId == null ? Optional.empty() : categories.findById(twitchId);
        String cover = cached.map(TwitchCategoryCache::getBoxArtUrl)
                .map(url -> url.replace("{width}x{height}", COVER_SIZE))
                .orElse(null);
        return new OutboundData.GameRef(twitchId, name, cached.map(TwitchCategoryCache::getIgdbId).orElse(null), cover);
    }
}
