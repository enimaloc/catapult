package fr.enimaloc.catapult.event.outbound;

import fr.enimaloc.catapult.domain.account.UserAccount;
import fr.enimaloc.catapult.domain.twitch.TwitchCategoryCache;
import fr.enimaloc.catapult.event.NoGameDetectedEvent;
import fr.enimaloc.catapult.repository.twitch.TwitchCategoryCacheRepository;
import fr.enimaloc.catapult.service.stream.SessionRecap;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OutboundEventPublisherTest {

    private static final Instant NOW = Instant.parse("2026-11-30T20:15:00Z");

    @Mock ApplicationEventPublisher events;
    @Mock TwitchCategoryCacheRepository categories;

    OutboundEventPublisher publisher;
    UserAccount user;

    @BeforeEach
    void setUp() {
        publisher = new OutboundEventPublisher(events, categories, Clock.fixed(NOW, ZoneOffset.UTC));
        user = new UserAccount();
        user.setId(UUID.randomUUID());
        lenient().when(categories.findById(anyString())).thenReturn(Optional.empty());
    }

    private OutboundEvent published() {
        ArgumentCaptor<OutboundEvent> event = ArgumentCaptor.forClass(OutboundEvent.class);
        verify(events).publishEvent(event.capture());
        return event.getValue();
    }

    @Test
    void categoryChangedByCatapult_carriesTheGamesWithWhatTheCacheKnows() {
        TwitchCategoryCache cached = new TwitchCategoryCache("509658", "Just Chatting",
                "https://static-cdn.jtvnw.net/ttv-boxart/509658-{width}x{height}.jpg");
        cached.setIgdbId("1234");
        when(categories.findById("509658")).thenReturn(Optional.of(cached));

        publisher.categoryChangedByCatapult(user, "509658", "Just Chatting", "1", "Factorio");

        OutboundEvent event = published();
        assertThat(event.user()).isSameAs(user);
        assertThat(event.type()).isEqualTo(OutboundEventType.CATEGORY_CHANGED_BY_CATAPULT);
        assertThat(event.occurredAt()).isEqualTo(NOW);
        assertThat(event.data()).isEqualTo(new OutboundData.CategoryChange(
                new OutboundData.GameRef("509658", "Just Chatting", "1234",
                        "https://static-cdn.jtvnw.net/ttv-boxart/509658-285x380.jpg"),
                new OutboundData.GameRef("1", "Factorio", null, null)));
    }

    @Test
    void categoryChangedManually_hasNoPreviousIdButKeepsItsName() {
        publisher.categoryChangedManually(user, "2", "Celeste", "Hades");

        OutboundData.CategoryChange data = (OutboundData.CategoryChange) published().data();
        assertThat(data.game()).isEqualTo(new OutboundData.GameRef("2", "Celeste", null, null));
        assertThat(data.previous()).isEqualTo(new OutboundData.GameRef(null, "Hades", null, null));
    }

    @Test
    void categoryChange_withoutPrevious_hasNullPrevious() {
        publisher.categoryChangedByCatapult(user, "2", "Celeste", null, null);

        assertThat(((OutboundData.CategoryChange) published().data()).previous()).isNull();
    }

    @Test
    void botToggled_namesTheDirection() {
        publisher.botToggled(user, false);
        assertThat(published().type()).isEqualTo(OutboundEventType.BOT_DISABLED);
    }

    @Test
    void raidedByMember_carriesTheRecap() {
        SessionRecap recap = new SessionRecap(List.of(), Duration.ofMinutes(90));
        publisher.raidedByMember(user, "raider_a", "RaiderA", recap);

        assertThat(published().data()).isEqualTo(new OutboundData.Raid("raider_a", "RaiderA", recap));
    }

    @Test
    void noGameDetected_isRepublishedAsAnOutboundEvent() {
        publisher.onNoGameDetected(new NoGameDetectedEvent(this, user));

        OutboundEvent event = published();
        assertThat(event.type()).isEqualTo(OutboundEventType.NO_GAME_DETECTED);
        assertThat(event.data()).isEqualTo(new OutboundData.None());
    }

    @Test
    void wireNames_areThePublicContract() {
        assertThat(Arrays.stream(OutboundEventType.values()).map(OutboundEventType::wireName)).containsExactly(
                "category.changed_by_catapult", "category.changed_manually", "stream.started", "bot.enabled",
                "bot.disabled", "game.none_detected", "raid.received_from_member", "achievement.unlocked",
                "stats.changed", "stats.threshold_crossed", "match.ended", "kill.scored", "player.died", "assist.made",
                "multikill.scored", "killstreak.reached", "round.won", "round.lost", "mvp.earned", "bomb.planted",
                "bomb.defused", "bomb.exploded", "clutch.won", "opening.kill", "teammate.ace", "match.started",
                "hero.level_up", "item.purchased", "roshan.killed", "aegis.picked_up", "tip.received", "building.lost",
                "buyback.used");
        assertThat(OutboundEventType.fromWire("stream.started")).contains(OutboundEventType.STREAM_STARTED);
        assertThat(OutboundEventType.fromWire("nope")).isEmpty();
    }

    private static final OutboundData.StatDelta ELO = new OutboundData.StatDelta("elo", "Elo", "1990", "2010",
            new BigDecimal("1990"), new BigDecimal("2010"));

    @Test
    void achievementUnlocked_completesTheGameFromTheCache() {
        TwitchCategoryCache cached = new TwitchCategoryCache("33214", "Fortnite", null);
        cached.setIgdbId("1905");
        when(categories.findById("33214")).thenReturn(Optional.of(cached));
        OutboundData.AchievementInfo info = new OutboundData.AchievementInfo("ACH_WIN", "Victoire", "Gagner une partie",
                "https://icon", new BigDecimal("12.5"), 10, NOW);

        publisher.achievementUnlocked(user, "33214", "Fortnite", "steam", info, Targets.NONE);

        OutboundEvent event = published();
        assertThat(event.type()).isEqualTo(OutboundEventType.ACHIEVEMENT_UNLOCKED);
        assertThat(event.data()).isEqualTo(new OutboundData.AchievementUnlocked(
                new OutboundData.GameRef("33214", "Fortnite", "1905", null), "steam", info));
    }

    @Test
    void statChanged_carriesBothValues() {
        publisher.statChanged(user, "32399", "Counter-Strike", "faceit", ELO, Targets.NONE);

        OutboundEvent event = published();
        assertThat(event.type()).isEqualTo(OutboundEventType.STATS_CHANGED);
        assertThat(event.targets()).isEqualTo(Targets.NONE);
        assertThat(event.data()).isEqualTo(new OutboundData.StatChanged(
                new OutboundData.GameRef("32399", "Counter-Strike", null, null), "faceit", ELO));
    }

    @Test
    void thresholdCrossed_carriesTheDirection() {
        publisher.thresholdCrossed(user, "32399", "Counter-Strike", "faceit", ELO, new BigDecimal("2000"), true, Targets.NONE);
        publisher.thresholdCrossed(user, "32399", "Counter-Strike", "faceit", ELO, new BigDecimal("2000"), false, Targets.NONE);

        ArgumentCaptor<OutboundEvent> events = ArgumentCaptor.forClass(OutboundEvent.class);
        verify(this.events, org.mockito.Mockito.times(2)).publishEvent(events.capture());
        OutboundData.ThresholdCrossed up = (OutboundData.ThresholdCrossed) events.getAllValues().get(0).data();
        OutboundData.ThresholdCrossed down = (OutboundData.ThresholdCrossed) events.getAllValues().get(1).data();
        assertThat(events.getAllValues().get(0).type()).isEqualTo(OutboundEventType.STATS_THRESHOLD_CROSSED);
        assertThat(up.direction()).isEqualTo("up");
        assertThat(down.direction()).isEqualTo("down");
        assertThat(up.threshold()).isEqualByComparingTo("2000");
        assertThat(up.stat()).isEqualTo(ELO);
    }

    @Test
    void matchEnded_carriesTheMatchAndItsTargets() {
        Targets targets = new Targets(java.util.Set.of(), true);
        OutboundData.MatchInfo match = new OutboundData.MatchInfo("EUW1_1", "win", NOW, 1800, "Victoire",
                java.util.Map.of("champion", "Ahri"));

        publisher.matchEnded(user, "21779", "League of Legends", "riot", match, targets);

        OutboundEvent event = published();
        assertThat(event.type()).isEqualTo(OutboundEventType.MATCH_ENDED);
        assertThat(event.type().gameEvent()).isTrue();
        assertThat(event.targets()).isEqualTo(targets);
        assertThat(event.data()).isEqualTo(new OutboundData.MatchEnded(
                new OutboundData.GameRef("21779", "League of Legends", null, null), "riot", "EUW1_1", "win", NOW, 1800,
                "Victoire", java.util.Map.of("champion", "Ahri")));
    }

    @Test
    void liveEvent_carriesItsTypeSummaryDetailAndTargets() {
        Targets targets = new Targets(java.util.Set.of(), true);

        publisher.liveEvent(user, "32399", "Counter-Strike", OutboundEventType.KILL_SCORED, "Kill à l'AK-47",
                java.util.Map.of("weapon", "AK-47"), targets);

        OutboundEvent event = published();
        assertThat(event.type()).isEqualTo(OutboundEventType.KILL_SCORED);
        assertThat(event.targets()).isEqualTo(targets);
        assertThat(event.data()).isEqualTo(new OutboundData.LiveGameEvent(
                new OutboundData.GameRef("32399", "Counter-Strike", null, null), "gsi", "Kill à l'AK-47",
                java.util.Map.of("weapon", "AK-47")));
    }

    @Test
    void liveEvent_refusesATypeThatIsNotLive() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> publisher.liveEvent(user, "1", "x",
                OutboundEventType.MATCH_ENDED, "x", java.util.Map.of(), new Targets(java.util.Set.of(), true)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
