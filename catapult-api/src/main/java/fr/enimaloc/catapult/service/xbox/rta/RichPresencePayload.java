package fr.enimaloc.catapult.service.xbox.rta;

import fr.enimaloc.catapult.service.xbox.XboxPresenceDetails;
import tools.jackson.databind.JsonNode;

import java.util.Set;

/** Stores what a {@code richpresence} payload (a subscription's data or an event) says into a member's state. */
final class RichPresencePayload {

    private RichPresencePayload() {
    }

    /**
     * Stores the titles {@code data} carries under {@code origin}: a payload with a presence state or details is
     * current, even without any game. One this cannot read only marks a change, so the presence is read again.
     */
    static void store(XboxPresenceState state, JsonNode data, Set<String> excludedTitleIds, String origin) {
        if (data == null || !data.isObject() || !(data.has("presenceDetails") || data.has("presenceState"))) {
            state.markDirty();
            return;
        }
        state.storeRealtime(XboxPresenceDetails.activeTitles(data.get("presenceDetails"), excludedTitleIds), origin);
    }
}
