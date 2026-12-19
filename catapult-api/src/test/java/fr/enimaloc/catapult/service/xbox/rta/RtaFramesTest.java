package fr.enimaloc.catapult.service.xbox.rta;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RtaFramesTest {

    @Test
    void subscribeFormat() {
        assertThat(RtaFrames.subscribe(1, "https://x")).isEqualTo("[1,1,\"https://x\"]");
    }

    @Test
    void presenceResourceIsTheDevicesOne() {
        assertThat(RtaFrames.presenceResource("2535"))
            .isEqualTo("http://userpresence.xboxlive.com/users/xuid(2535)/devices");
    }

    @Test
    void parsesAck() {
        assertThat(RtaFrames.parse("[1,1,0,42,{\"devices\":[]}]")).isInstanceOfSatisfying(RtaFrames.SubscribeAck.class,
            ack -> assertThat(List.of(ack.sequence(), ack.status(), (int) ack.subscriptionId())).containsExactly(1, 0, 42));
    }

    @Test
    void parsesErrorAckWithoutSubscriptionId() {
        assertThat(RtaFrames.parse("[1,2,1,\"The specified resource name is not available through RTA.\"]"))
            .isInstanceOfSatisfying(RtaFrames.SubscribeAck.class, ack -> {
                assertThat(List.of(ack.sequence(), ack.status(), (int) ack.subscriptionId())).containsExactly(2, 1, -1);
                assertThat(ack.data().isMissingNode()).isTrue();
            });
    }

    @Test
    void parsesEvent() {
        assertThat(RtaFrames.parse("[3,0,\"Scarlett:true\"]")).isInstanceOfSatisfying(RtaFrames.Event.class,
            event -> assertThat(event.subscriptionId()).isZero());
    }

    @Test
    void richPresenceResource() {
        assertThat(RtaFrames.richPresenceResource("2535"))
            .isEqualTo("https://userpresence.xboxlive.com/users/xuid(2535)/richpresence");
    }

    @Test
    void eventCarriesItsData() {
        RtaFrames.Frame frame = RtaFrames.parse("[3,7,{\"presenceState\":\"Online\",\"presenceDetails\":[]}]");

        assertThat(frame).isInstanceOfSatisfying(RtaFrames.Event.class, event -> {
            assertThat(event.subscriptionId()).isEqualTo(7);
            assertThat(event.data().get("presenceState").asString()).isEqualTo("Online");
        });
        assertThat(((RtaFrames.Event) RtaFrames.parse("[3,7]")).data().isMissingNode()).isTrue();
    }

    @Test
    void ackCarriesItsData() {
        RtaFrames.Frame frame = RtaFrames.parse("[1,2,0,9,{\"presenceDetails\":[{\"titleId\":\"1\"}]}]");

        assertThat(frame).isInstanceOfSatisfying(RtaFrames.SubscribeAck.class,
            ack -> assertThat(ack.data().get("presenceDetails").isArray()).isTrue());
    }

    @Test
    void parsesResync() {
        assertThat(RtaFrames.parse("[4]")).isEqualTo(new RtaFrames.Resync());
    }

    @Test
    void garbageIsOther() {
        assertThat(RtaFrames.parse("nope")).isInstanceOf(RtaFrames.Other.class);
        assertThat(RtaFrames.parse("{\"a\":1}")).isInstanceOf(RtaFrames.Other.class);
        assertThat(RtaFrames.parse("[]")).isInstanceOf(RtaFrames.Other.class);
    }
}
