package fr.enimaloc.catapult.service.xbox;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class XboxPresenceDetailsTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static JsonNode details(String json) {
        return JSON.readTree(json);
    }

    @Test
    void readsTheReadmeExample() {
        JsonNode payload = JSON.readTree("""
            {"xuid":1234567890123456,"devicetype":"XboxOne","titleid":0,"string1":"Minecraft","string2":"",
             "presenceState":"Online","presenceText":"Minecraft",
             "presenceDetails":[{"isBroadcasting":false,"device":"iOS","presenceText":"Minecraft","state":"Active",
                                 "titleId":"1810924247","isGame":true,"isPrimary":true,"richPresenceText":""}]}
            """);

        assertThat(XboxPresenceDetails.activeTitles(payload.get("presenceDetails"), Set.of()))
            .containsExactly(new XboxActiveTitle("1810924247", "Minecraft"));
    }

    @Test
    void primaryFirst() {
        JsonNode node = details("""
            [{"titleId":"1","presenceText":"Background game","state":"Active","isGame":true,"isPrimary":false},
             {"titleId":"2","presenceText":"Main game","state":"Active","isGame":true,"isPrimary":true}]
            """);

        assertThat(XboxPresenceDetails.activeTitles(node, Set.of()))
            .extracting(XboxActiveTitle::titleId).containsExactly("2", "1");
    }

    @Test
    void skipsAppsAndInactive() {
        JsonNode node = details("""
            [{"titleId":"1","presenceText":"Twitch","state":"Active","isGame":false,"isPrimary":true},
             {"titleId":"2","presenceText":"Paused game","state":"Inactive","isGame":true},
             {"titleId":"3","presenceText":"Home","state":"Active","isGame":true},
             {"titleId":"4","presenceText":"Online","state":"Active","isGame":true},
             {"titleId":"5","presenceText":"Halo","state":"active","isGame":true}]
            """);

        assertThat(XboxPresenceDetails.activeTitles(node, Set.of()))
            .containsExactly(new XboxActiveTitle("5", "Halo"));
    }

    @Test
    void titleIdAsNumberOrText_nameFallsBackToTitleName_duplicatesDropped() {
        JsonNode node = details("""
            [{"titleId":1810924247,"titleName":"Minecraft","state":"Active","isGame":true},
             {"titleId":"1810924247","presenceText":"Minecraft","state":"Active","isGame":true},
             {"presenceText":"No id","state":"Active","isGame":true},
             "garbage", null]
            """);

        assertThat(XboxPresenceDetails.activeTitles(node, Set.of()))
            .containsExactly(new XboxActiveTitle("1810924247", "Minecraft"));
    }

    @Test
    void notAnArrayGivesNothing() {
        assertThat(XboxPresenceDetails.activeTitles(details("{\"titleId\":\"1\"}"), Set.of())).isEmpty();
        assertThat(XboxPresenceDetails.activeTitles(null, Set.of())).isEmpty();
        assertThat(XboxPresenceDetails.activeTitles(details("\"text\""), Set.of())).isEmpty();
    }

    @Test
    void excludedIdsAreSkipped() {
        JsonNode node = details("""
            [{"titleId":"1626579248","presenceText":"Excluded","state":"Active","isGame":true},
             {"titleId":"2","presenceText":"Kept","state":"Active","isGame":true}]
            """);

        assertThat(XboxPresenceDetails.activeTitles(node, Set.of("1626579248")))
            .extracting(XboxActiveTitle::titleId).containsExactly("2");
    }

    @Test
    void readsPeoplehubPascalCaseFields() {
        JsonNode node = details("""
            [{"Device":"Scarlett","PresenceText":"Home","State":"Active","TitleId":"750323071",
              "IsPrimary":false,"IsGame":false,"RichPresenceText":null},
             {"Device":"Scarlett","PresenceText":"Some Game","State":"Active","TitleId":"2000000001",
              "IsPrimary":true,"IsGame":true,"RichPresenceText":null},
             {"Device":"WindowsOneCore","PresenceText":"Online","State":"Active","TitleId":"704208617",
              "IsPrimary":false,"IsGame":false,"RichPresenceText":null}]
            """);

        assertThat(XboxPresenceDetails.activeTitles(node, Set.of()))
            .containsExactly(new XboxActiveTitle("2000000001", "Some Game"));
    }

    @Test
    void richPresenceSuffixIsDroppedFromTheTitleName() {
        JsonNode node = details("""
            [{"PresenceText":"Some Game - Exploring the beach","State":"Active","TitleId":"2000000001",
              "IsPrimary":true,"IsGame":true,"RichPresenceText":"Exploring the beach"},
             {"presenceText":"Other - Game","state":"Active","titleId":"2000000002",
              "isPrimary":false,"isGame":true,"richPresenceText":""}]
            """);

        assertThat(XboxPresenceDetails.activeTitles(node, Set.of()))
            .containsExactly(new XboxActiveTitle("2000000001", "Some Game"),
                new XboxActiveTitle("2000000002", "Other - Game"));
    }
}
