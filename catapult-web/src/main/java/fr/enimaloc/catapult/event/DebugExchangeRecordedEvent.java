package fr.enimaloc.catapult.event;

import java.util.UUID;

/**
 * catapult-api stored exchange {@code id} for {@code memberId}, in debug mode (AdminEventRedisBridge): the admins'
 * pages are told (NavEventStreamController), a debug page of that member reloads its list.
 */
public record DebugExchangeRecordedEvent(UUID memberId, UUID id) {
}
