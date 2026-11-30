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
                "bot.disabled", "game.none_detected", "raid.received_from_member");
        assertThat(OutboundEventType.fromWire("stream.started")).contains(OutboundEventType.STREAM_STARTED);
        assertThat(OutboundEventType.fromWire("nope")).isEmpty();
    }
}
