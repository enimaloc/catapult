package fr.enimaloc.catapult.service.stream.external;

import java.util.Collection;
import java.util.Map;

/** Reads which channels outside Catapult are live. */
public interface ExternalStreamsClient {

    /**
     * The channels among {@code twitchIds} that are live, by Twitch id; a channel absent from the result is offline.
     *
     * @throws ExternalStreamsUnavailableException when the answer does not allow to conclude
     */
    Map<String, ExternalStream> liveStreams(Collection<String> twitchIds);
}
