package fr.enimaloc.catapult.getter;

import java.util.Locale;
import java.util.Optional;

/** Titlehub's view of a title; {@code type} is null when Titlehub did not answer or gave none. */
record XboxTitleDetail(String type, Optional<String> productId) {
    static final XboxTitleDetail EMPTY = new XboxTitleDetail(null, Optional.empty());

    /** A non-blank type that does not name a game ("Game", "DGame"...) is an app (Microsoft Store, Twitch...). */
    boolean isApp() {
        return type != null && !type.isBlank() && !type.toLowerCase(Locale.ROOT).contains("game");
    }
}
