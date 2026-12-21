package fr.enimaloc.catapult.service.xbox.rta;

/**
 * How a member's Xbox presence is read, one per variant of experiment {@value XboxRealtimeGate#EXPERIMENT_KEY}:
 * <ul>
 *   <li>{@link #CONTROL}: over REST ({@code userpresence}) on every cycle, no socket;</li>
 *   <li>{@link #DEVICES}: their socket follows {@code /devices}, the presence is read again over REST after a change;</li>
 *   <li>{@link #RICHPRESENCE}: their socket also follows {@code /richpresence}, whose events carry the game;</li>
 *   <li>{@link #FRIEND}: as {@link #DEVICES}, and the Catapult friend account's socket follows their
 *       {@code /richpresence};</li>
 *   <li>{@link #PEOPLEHUB}: as {@link #DEVICES}, but the presence is read again through peoplehub.</li>
 * </ul>
 */
public enum XboxPresenceVariant {
    CONTROL("control"),
    DEVICES("enabled"),
    RICHPRESENCE("richpresence"),
    FRIEND("friend"),
    PEOPLEHUB("peoplehub");

    private final String key;

    XboxPresenceVariant(String key) {
        this.key = key;
    }

    /** The variant's key in the experiment. */
    public String key() {
        return key;
    }

    /** The variant of {@code key}; one this code doesn't know (added in the admin) reads as {@link #DEVICES}. */
    public static XboxPresenceVariant ofKey(String key) {
        for (XboxPresenceVariant variant : values()) {
            if (variant.key.equals(key)) {
                return variant;
            }
        }
        return DEVICES;
    }
}
