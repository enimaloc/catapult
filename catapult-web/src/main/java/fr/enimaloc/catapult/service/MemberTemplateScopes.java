package fr.enimaloc.catapult.service;

import fr.enimaloc.catapult.common.dto.channel.UserSettingsDto;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateScope;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The template scopes a member writes in, read from what catapult-api tells of their experiments in their settings:
 * the title's ({@link UserSettingsDto#titleConditionsAvailable()}, {@link UserSettingsDto#titleDropsAvailable()},
 * {@link UserSettingsDto#titleGuestStars()}) and the event messages' ({@link UserSettingsDto#templateEventExperiments()}).
 * The help under each field and the field's live check use them, the save is checked by catapult-api.
 */
public final class MemberTemplateScopes {

    private MemberTemplateScopes() {
    }

    /**
     * The experiments a title is written under, as catapult-api's {@code titleScope}: the conditions, the drops (only
     * told with the conditions) and the Guest Star guests; none without settings.
     */
    public static Set<String> titleExperiments(UserSettingsDto settings) {
        Set<String> open = new HashSet<>();
        if (settings == null) return Set.of();
        if (Boolean.TRUE.equals(settings.titleConditionsAvailable())) {
            open.add(TemplateCatalog.TITLE_CONDITIONS_EXPERIMENT);
        }
        if (Boolean.TRUE.equals(settings.titleDropsAvailable())) open.add(TemplateCatalog.DROPS_EXPERIMENT);
        if (settings.titleGuestStars() != null) open.add(TemplateCatalog.GUEST_STARS_EXPERIMENT);
        return Set.copyOf(open);
    }

    /** The member's title scope ({@link #titleExperiments}). */
    public static TemplateScope title(UserSettingsDto settings) {
        return TemplateCatalog.title(titleExperiments(settings));
    }

    /**
     * The experiments an event message (Twitchat, Discord) is written under, as catapult-api tells them (the drops
     * and the guests, its own and not the title's); none when it told none.
     */
    public static Set<String> eventExperiments(UserSettingsDto settings) {
        if (settings == null || settings.templateEventExperiments() == null) return Set.of();
        return Set.copyOf(settings.templateEventExperiments());
    }

    /** The Twitchat event {@code key}'s scope under {@code open}. */
    public static TemplateScope twitchat(String key, Set<String> open) {
        return TemplateCatalog.eventForTwitchat(key).forExperiments(open);
    }

    /** The scope of the outbound event {@code wire} under {@code open}. */
    public static TemplateScope event(String wire, Set<String> open) {
        return TemplateCatalog.event(wire).forExperiments(open);
    }

    /**
     * What a Discord message may use whatever the webhook subscribes to, as catapult-api checks it: every game event
     * (the events a webhook can't subscribe to, {@code subscribable} being the ones it can), routed to it by the
     * cards.
     */
    public static TemplateScope discordBase(Collection<String> subscribable, Set<String> open) {
        List<TemplateScope> scopes = new ArrayList<>();
        for (TemplateScope scope : TemplateCatalog.allEvents()) {
            if (!subscribable.contains(wire(scope))) scopes.add(scope);
        }
        if (scopes.isEmpty()) scopes.addAll(TemplateCatalog.allEvents());
        return TemplateScope.union(scopes.toArray(TemplateScope[]::new)).forExperiments(open);
    }

    /** What a Discord message subscribed to every event ({@code *}) may use: every event's variables. */
    public static TemplateScope discordAll(Set<String> open) {
        return TemplateScope.union(TemplateCatalog.allEvents().toArray(TemplateScope[]::new)).forExperiments(open);
    }

    /** {@code event:match.ended} → {@code match.ended}. */
    private static String wire(TemplateScope scope) {
        return scope.id().substring(scope.id().indexOf(':') + 1);
    }
}
