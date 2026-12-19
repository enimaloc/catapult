package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.event.DebugExchangeRecordedEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Relays the catapult-api events of the admin channel (catapult:events:admin, envelope {name, data, ts}) the admins'
 * pages follow: for now {@value #DEBUG_EXCHANGE} ({@code {memberId, id}}) as a {@link DebugExchangeRecordedEvent}.
 * Every catapult-web instance gets every event; any other name is left out. Not in mock mode.
 */
@Slf4j
@Configuration
@Profile("!mock")
public class AdminEventRedisBridge {

    static final String ADMIN = "catapult:events:admin";
    static final String DEBUG_EXCHANGE = "debug.exchange.recorded";
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Bean
    RedisMessageListenerContainer adminEventListener(RedisConnectionFactory connectionFactory,
                                                     ApplicationEventPublisher events) {
        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        // Started by startAdminEventListener, which survives an absent Redis.
        container.setAutoStartup(false);
        container.addMessageListener((message, pattern) -> forward(events,
                new String(message.getBody(), StandardCharsets.UTF_8)), new ChannelTopic(ADMIN));
        return container;
    }

    /** A Redis that is down at boot costs the live debug pages, not the whole web. */
    @Bean
    ApplicationRunner startAdminEventListener(RedisMessageListenerContainer adminEventListener) {
        return args -> {
            try {
                adminEventListener.start();
            } catch (RuntimeException e) {
                log.error("Admin events will not be relayed, Redis is unreachable", e);
            }
        };
    }

    static void forward(ApplicationEventPublisher events, String body) {
        try {
            JsonNode envelope = JSON.readTree(body);
            if (!DEBUG_EXCHANGE.equals(envelope.path("name").asString(null))) return;
            JsonNode data = envelope.path("data");
            events.publishEvent(new DebugExchangeRecordedEvent(UUID.fromString(data.path("memberId").asString()),
                    UUID.fromString(data.path("id").asString())));
        } catch (RuntimeException e) {
            log.warn("Dropped a malformed admin event: {}", e.getMessage());
        }
    }
}
