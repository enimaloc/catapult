package fr.enimaloc.catapult.service.xbox.rta;

import org.junit.jupiter.api.Test;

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
        assertThat(RtaFrames.parse("[1,1,0,42,{\"devices\":[]}]")).isEqualTo(new RtaFrames.SubscribeAck(1, 0, 42));
    }

    @Test
    void parsesErrorAckWithoutSubscriptionId() {
        assertThat(RtaFrames.parse("[1,2,1,\"The specified resource name is not available through RTA.\"]"))
            .isEqualTo(new RtaFrames.SubscribeAck(2, 1, -1));
    }

    @Test
    void parsesEvent() {
        assertThat(RtaFrames.parse("[3,0,\"Scarlett:true\"]")).isEqualTo(new RtaFrames.Event(0));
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
