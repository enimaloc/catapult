package fr.enimaloc.catapult.simulation.twitch;

import fr.enimaloc.catapult.service.stream.external.ExternalStream;
import fr.enimaloc.catapult.service.stream.external.ExternalStreamsClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory {@link ExternalStreamsClient}: the control panel sets which outside channels are live. */
@Primary
@Component
@ConditionalOnBooleanProperty("catapult.simulation.enabled")
public class SimulatedExternalStreamsClient implements ExternalStreamsClient {

    private final Map<String, ExternalStream> live = new ConcurrentHashMap<>();

    @Override
    public Map<String, ExternalStream> liveStreams(Collection<String> twitchIds) {
        Map<String, ExternalStream> result = new HashMap<>();
        for (String id : twitchIds) {
            ExternalStream stream = live.get(id);
            if (stream != null) {
                result.put(id, stream);
            }
        }
        return result;
    }

    public void setLive(ExternalStream stream) {
        live.put(stream.twitchId(), stream);
    }

    public void setOffline(String twitchId) {
        live.remove(twitchId);
    }

    /** The channel's current live stream, when it is live. */
    public java.util.Optional<ExternalStream> find(String twitchId) {
        return java.util.Optional.ofNullable(live.get(twitchId));
    }
}
