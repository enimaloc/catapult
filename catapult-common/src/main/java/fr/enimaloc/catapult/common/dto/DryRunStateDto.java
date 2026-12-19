package fr.enimaloc.catapult.common.dto;

import java.time.Instant;

/**
 * Whether a member is in dry run (Catapult writes nothing public on their Twitch channel), and since when (null when
 * off). {@code reenableable}: out of it, they switched off the one an admin had put them in and may switch it back on
 * themself; boxed so an older API that doesn't send it reads as false.
 */
public record DryRunStateDto(boolean active, Instant since, Boolean reenableable) {

    public static final DryRunStateDto OFF = new DryRunStateDto(false, null);

    public DryRunStateDto {
        reenableable = reenableable != null && reenableable;
    }

    /** A state without the right to switch it back on. */
    public DryRunStateDto(boolean active, Instant since) {
        this(active, since, false);
    }

    /** Out of dry run, with the right to switch it back on. */
    public static DryRunStateDto reenableableOff() {
        return new DryRunStateDto(false, null, true);
    }
}
