package fr.enimaloc.catapult.common.dto.webhook;

import java.util.List;

/**
 * A webhook as created or edited: {@code url} null on an edit keeps the saved one; {@code format} GENERIC or
 * DISCORD; {@code events} {@code ["*"]} or public event names; {@code discordContent} only for DISCORD;
 * {@code enabled} null keeps the current state (enabled on creation).
 */
public record WebhookRequest(String name, String url, String format, List<String> events, String discordContent,
                             Boolean enabled) {
}
