package fr.enimaloc.catapult.service.stream.external;

import java.time.Instant;

/** A live stream of a channel outside Catapult, as Helix reports it. */
public record ExternalStream(String twitchId, String streamId, String categoryId, String categoryName,
                             Instant startedAt) {}
