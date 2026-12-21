package fr.enimaloc.catapult.service.xbox.rta;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.MissingNode;

/**
 * Xbox Live Real-Time Activity frames, as observed on {@code rta.xboxlive.com.V2}: JSON arrays whose first element is
 * the message type. A subscription answers {@code [1,seq,0,subId,data]}, or {@code [1,seq,status,"message"]} when
 * refused; a change comes as {@code [3,subId,data]} and a resync request as {@code [4,...]}.
 */
final class RtaFrames {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final int SUBSCRIBE = 1;
    private static final int EVENT = 3;
    private static final int RESYNC = 4;
    /** A subscription's status when Xbox holds no data for the resource yet. */
    static final int NO_RESOURCE_DATA = 3;

    private RtaFrames() {
    }

    sealed interface Frame permits SubscribeAck, Event, Resync, Other {}

    /**
     * {@code subscriptionId} is -1 when the subscription was refused; {@code data} is the resource's current content
     * (a missing node when refused).
     */
    record SubscribeAck(int sequence, int status, long subscriptionId, JsonNode data) implements Frame {}

    /** {@code data} is what changed (a missing node when the frame has none). */
    record Event(long subscriptionId, JsonNode data) implements Frame {}

    record Resync() implements Frame {}

    record Other(String raw) implements Frame {}

    static String subscribe(int sequence, String resourceUri) {
        return "[" + SUBSCRIBE + "," + sequence + "," + JSON.writeValueAsString(resourceUri) + "]";
    }

    /**
     * The member's presence on all their devices: its events only say a device went on or off. The 2026-12-01 spike
     * saw {@code /presence} and {@code /devices/current/titles/current} refused, and {@code /richpresence} answer
     * status 3 ("no data"), see {@link #richPresenceResource}.
     */
    static String presenceResource(String xuid) {
        return "http://userpresence.xboxlive.com/users/xuid(" + xuid + ")/devices";
    }

    /**
     * The member's rich presence, whose events carry the running titles ({@code presenceDetails}). Xbox answers status
     * 3 while it holds no data for it, so the subscription is asked again later.
     */
    static String richPresenceResource(String xuid) {
        return "https://userpresence.xboxlive.com/users/xuid(" + xuid + ")/richpresence";
    }

    static Frame parse(String text) {
        JsonNode node;
        try {
            node = JSON.readTree(text);
        } catch (RuntimeException e) {
            return new Other(text);
        }
        if (node == null || !node.isArray() || node.isEmpty() || !node.get(0).isIntegralNumber()) {
            return new Other(text);
        }
        return switch (node.get(0).asInt()) {
            case SUBSCRIBE -> node.size() >= 3
                ? new SubscribeAck(node.get(1).asInt(), node.get(2).asInt(),
                    node.size() >= 4 && node.get(3).isIntegralNumber() ? node.get(3).asLong() : -1,
                    node.size() >= 5 && node.get(3).isIntegralNumber() ? node.get(4) : MissingNode.getInstance())
                : new Other(text);
            case EVENT -> node.size() >= 2
                ? new Event(node.get(1).asLong(), node.size() >= 3 ? node.get(2) : MissingNode.getInstance())
                : new Other(text);
            case RESYNC -> new Resync();
            default -> new Other(text);
        };
    }
}
