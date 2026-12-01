package fr.enimaloc.catapult.service.mock;

import fr.enimaloc.catapult.common.dto.DryRunStateDto;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The mock's member dry run: who is in it and since when, answering like catapult-api (putting a member already in
 * it is refused, taking one out who is not is a no-op), and who switched it off themself and may switch it back on.
 * Nothing is held back for real: the mock changes no channel.
 */
class MockDryRunStore {
    private final Clock clock;
    private final Map<UUID, Instant> since = new HashMap<>();
    private final java.util.Set<UUID> reenableable = new java.util.HashSet<>();

    MockDryRunStore(Clock clock, UUID seededMember) {
        this.clock = clock;
        since.put(seededMember, clock.instant().minus(1, ChronoUnit.HOURS));
    }

    synchronized boolean active(UUID member) {
        return since.containsKey(member);
    }

    synchronized boolean reenableable(UUID member) {
        return reenableable.contains(member);
    }

    synchronized DryRunStateDto state(UUID member) {
        Instant at = since.get(member);
        if (at != null) return new DryRunStateDto(true, at);
        return reenableable.contains(member) ? DryRunStateDto.reenableableOff() : DryRunStateDto.OFF;
    }

    /** An admin's: 200 once on, 409 when already on; the member's right to do it themself is spent. */
    synchronized int enable(UUID member) {
        if (since.putIfAbsent(member, clock.instant()) != null) return 409;
        reenableable.remove(member);
        return 200;
    }

    /** An admin's: also takes away the member's right to switch it back on. */
    synchronized int disable(UUID member) {
        since.remove(member);
        reenableable.remove(member);
        return 204;
    }

    /** The member's own: they keep the right to switch it back on. */
    synchronized int disableByMember(UUID member) {
        if (since.remove(member) != null) reenableable.add(member);
        return 204;
    }

    /** The member's own way back in: 403 without the right, 409 when already on. */
    synchronized int reenable(UUID member) {
        if (since.containsKey(member)) return 409;
        if (!reenableable.remove(member)) return 403;
        since.put(member, clock.instant());
        return 200;
    }
}
