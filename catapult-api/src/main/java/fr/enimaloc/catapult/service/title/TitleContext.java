package fr.enimaloc.catapult.service.title;

import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateValues;
import fr.enimaloc.catapult.common.template.ValueUnavailableException;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * What a title template is rendered with: its variables' values and its conditions' (the named conditions of
 * {@link TemplateCatalog#TITLE}, an absent one being false). {@code title} and {@code originalTitle} are read only when
 * a chosen branch uses them, unreadable a {@link ValueUnavailableException}; the caller memoizes them. {@code dropName} and {@code dropEnd} are null without a running campaign,
 * {@code guestStars} (the Guest Star guests on air, their names joined) and {@code guestStarMentions} (the same, as
 * mentions) without guests or outside its experiment.
 */
public record TitleContext(String game, String category, Supplier<Optional<String>> title,
                           Supplier<Optional<String>> originalTitle, Map<String, Boolean> conditions,
                           String dropName, String dropEnd, String guestStars, String guestStarMentions)
        implements TemplateValues {

    /** Without guest stars. */
    public TitleContext(String game, String category, Supplier<Optional<String>> title,
                        Supplier<Optional<String>> originalTitle, Map<String, Boolean> conditions,
                        String dropName, String dropEnd) {
        this(game, category, title, originalTitle, conditions, dropName, dropEnd, null, null);
    }

    /** With the guests' names only, mentioned as they are named. */
    public TitleContext(String game, String category, Supplier<Optional<String>> title,
                        Supplier<Optional<String>> originalTitle, Map<String, Boolean> conditions,
                        String dropName, String dropEnd, String guestStars) {
        this(game, category, title, originalTitle, conditions, dropName, dropEnd, guestStars, null);
    }

    /** This context with {@code guestStars} as its guests, without their mentions. */
    public TitleContext withGuestStars(String guestStars) {
        return withGuestStars(guestStars, null);
    }

    /** This context with {@code guestStars} as its guests and their {@code mentions}, {@code HAS_GUEST_STARS} following them. */
    public TitleContext withGuestStars(String guestStars, String mentions) {
        Map<String, Boolean> withGuests = new HashMap<>(conditions);
        withGuests.put("HAS_GUEST_STARS", guestStars != null && !guestStars.isBlank());
        return new TitleContext(game, category, title, originalTitle, withGuests, dropName, dropEnd, guestStars,
                mentions);
    }

    /** The value of the title's variable {@code name} ({@code GAME_NAME}, not its alias); null for any other name. */
    @Override
    public String value(String name) {
        return switch (name) {
            case "GAME_NAME" -> orEmpty(game);
            case "CATEGORY" -> orEmpty(category);
            case "DROP_NAME" -> orEmpty(dropName);
            case "DROP_END" -> orEmpty(dropEnd);
            case "GUEST_STARS" -> orEmpty(guestStars);
            case "@GUEST_STARS" -> orEmpty(guestStarMentions);
            case "TITLE" -> title.get().orElseThrow(() -> new ValueUnavailableException(name));
            case "ORIGINAL_TITLE" -> originalTitle.get().orElseThrow(() -> new ValueUnavailableException(name));
            default -> null;
        };
    }

    /** The title's named condition {@code name}, false when absent from {@link #conditions}; null for any other. */
    @Override
    public Boolean condition(String name) {
        return TemplateCatalog.TITLE.hasCondition(name) ? Boolean.TRUE.equals(conditions.get(name)) : null;
    }

    private static String orEmpty(String s) {
        return s == null ? "" : s;
    }
}
