package fr.enimaloc.catapult.simulation.twitch;

import fr.enimaloc.catapult.service.stream.external.ExternalStream;
import fr.enimaloc.catapult.service.stream.external.ExternalStreamsClient;
import fr.enimaloc.catapult.service.stream.external.HelixExternalStreamsClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link ExternalStreamsClient} for the simulation: the control panel sets which simulated outside channels
 * ({@link #SIM_PREFIX} ids) are live, held in memory; any other id is a real channel and is read from Helix.
 */
@Primary
@Component
@ConditionalOnBooleanProperty("catapult.simulation.enabled")
public class SimulatedExternalStreamsClient implements ExternalStreamsClient {

    /** Ids of the channels the panel simulates. */
    public static final String SIM_PREFIX = "sim-ext-";

    private final Map<String, ExternalStream> live = new ConcurrentHashMap<>();
    private final HelixExternalStreamsClient real;

    public SimulatedExternalStreamsClient(HelixExternalStreamsClient real) {
        this.real = real;
    }

    @Override
    public Map<String, ExternalStream> liveStreams(Collection<String> twitchIds) {
        Map<String, ExternalStream> result = new HashMap<>();
        List<String> realIds = new ArrayList<>();
        for (String id : twitchIds) {
            if (!id.startsWith(SIM_PREFIX)) {
                realIds.add(id);
                continue;
            }
            ExternalStream stream = live.get(id);
            if (stream != null) {
                result.put(id, stream);
            }
        }
        if (!realIds.isEmpty()) {
            result.putAll(real.liveStreams(realIds));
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
    public Optional<ExternalStream> find(String twitchId) {
        return Optional.ofNullable(live.get(twitchId));
    }
}
