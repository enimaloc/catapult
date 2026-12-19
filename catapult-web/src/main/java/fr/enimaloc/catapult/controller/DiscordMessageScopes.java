package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.service.MemberTemplateScopes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What the webhooks card's Discord message may use, as catapult-api checks it ({@code WebhookBodies.subscribedScopes}):
 * the events the webhook subscribes to, and every game event, routed to it by the cards. {@code help} lists every
 * event's (what a webhook subscribed to all of them may use), {@code scopeJson} is the same for the field's live check;
 * the page narrows it to the subscription as it is picked: {@code baseJson} (the game events) with each picked event's
 * {@code events} scope (channel-webhooks.js).
 */
public record DiscordMessageScopes(TemplateScope help, String scopeJson, String baseJson, Map<String, String> events) {

    /** For a member whose event messages have {@code open} experiments; {@code eventTypes} those a webhook picks. */
    public static DiscordMessageScopes of(List<String> eventTypes, Set<String> open) {
        TemplateScope all = MemberTemplateScopes.discordAll(open);
        Map<String, String> events = new LinkedHashMap<>();
        for (String type : eventTypes) {
            try {
                events.put(type, TemplateScopes.json(MemberTemplateScopes.event(type, open)));
            } catch (IllegalArgumentException e) {
                // an event the catalogue doesn't know: its box narrows nothing
            }
        }
        return new DiscordMessageScopes(all, TemplateScopes.json(all),
                TemplateScopes.json(MemberTemplateScopes.discordBase(eventTypes, open)), events);
    }
}
