package fr.enimaloc.catapult.domain.webhook;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookTest {

    private static Webhook webhook(String events) {
        Webhook webhook = new Webhook();
        webhook.setEvents(events);
        return webhook;
    }

    @Test
    void allEventsSubscriptionNoLongerCoversGameEvents() {
        Webhook all = webhook("*");

        assertThat(all.subscribesTo("stats.changed")).isFalse();
        assertThat(all.subscribesTo("achievement.unlocked")).isFalse();
        assertThat(all.subscribesTo("stats.threshold_crossed")).isFalse();
        assertThat(all.subscribesTo("stream.started")).isTrue();
    }

    @Test
    void aListedGameEventIsNotCoveredEither() {
        assertThat(webhook("stats.changed,bot.enabled").subscribesTo("stats.changed")).isFalse();
        assertThat(webhook("stats.changed,bot.enabled").subscribesTo("bot.enabled")).isTrue();
    }
}
