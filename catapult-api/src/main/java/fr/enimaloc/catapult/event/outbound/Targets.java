package fr.enimaloc.catapult.event.outbound;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Where one game event goes: the webhooks that receive it, and whether Twitchat does. */
public record Targets(Set<UUID> webhookIds, boolean twitchat) {

    public static final Targets NONE = new Targets(Set.of(), false);

    public Targets {
        webhookIds = Set.copyOf(webhookIds);
    }

    public boolean isEmpty() {
        return webhookIds.isEmpty() && !twitchat;
    }

    public Targets union(Targets other) {
        Set<UUID> ids = new HashSet<>(webhookIds);
        ids.addAll(other.webhookIds);
        return new Targets(ids, twitchat || other.twitchat);
    }
}
