package fr.enimaloc.catapult.getter;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * What is known of a title: its Titlehub type (null when Titlehub did not answer or gave none), its Store Product ID
 * (from {@link XboxProductIdLookup}) and the Titlehub {@code AvailabilityId}s, which older versions stored as the
 * binding's source id and which are only kept to move those bindings to the Product ID.
 */
record XboxTitleDetail(String type, Optional<String> productId, List<String> availabilityIds) {
    static final XboxTitleDetail EMPTY = new XboxTitleDetail(null, Optional.empty(), List.of());

    XboxTitleDetail(String type, Optional<String> productId) {
        this(type, productId, List.of());
    }

    /** A non-blank type that does not name a game ("Game", "DGame"...) is an app (Microsoft Store, Twitch...). */
    boolean isApp() {
        return type != null && !type.isBlank() && !type.toLowerCase(Locale.ROOT).contains("game");
    }
}
