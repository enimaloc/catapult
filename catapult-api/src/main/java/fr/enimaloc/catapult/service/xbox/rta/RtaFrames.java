package fr.enimaloc.catapult.service.xbox.rta;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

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

    private RtaFrames() {
    }

    sealed interface Frame permits SubscribeAck, Event, Resync, Other {}

    /** {@code subscriptionId} is -1 when the subscription was refused. */
    record SubscribeAck(int sequence, int status, long subscriptionId) implements Frame {}

    record Event(long subscriptionId) implements Frame {}

    record Resync() implements Frame {}

    record Other(String raw) implements Frame {}

    static String subscribe(int sequence, String resourceUri) {
        return "[" + SUBSCRIBE + "," + sequence + "," + JSON.writeValueAsString(resourceUri) + "]";
    }

    /**
     * The member's presence on all their devices. Only this resource (on {@code http}) is accepted by RTA:
     * {@code /presence}, {@code /richpresence} and {@code /devices/current/titles/current} are refused.
     */
    static String presenceResource(String xuid) {
        return "http://userpresence.xboxlive.com/users/xuid(" + xuid + ")/devices";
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
                    node.size() >= 4 && node.get(3).isIntegralNumber() ? node.get(3).asLong() : -1)
                : new Other(text);
            case EVENT -> node.size() >= 2 ? new Event(node.get(1).asLong()) : new Other(text);
            case RESYNC -> new Resync();
            default -> new Other(text);
        };
    }
}
