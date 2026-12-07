package fr.enimaloc.catapult.service.gsi;

import fr.enimaloc.catapult.domain.binding.GameBinding;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GsiGameTest {

    @Test
    void foundByAppIdSlugAndSteamBindingOnly() {
        assertThat(GsiGame.ofAppId("730")).contains(GsiGame.CS2);
        assertThat(GsiGame.ofSlug("dota2")).contains(GsiGame.DOTA2);
        assertThat(GsiGame.of(GameBinding.SourceType.STEAM, "570")).contains(GsiGame.DOTA2);
        assertThat(GsiGame.of(GameBinding.SourceType.XBOX, "730")).isEmpty();
        assertThat(GsiGame.of(GameBinding.SourceType.STEAM, "440")).isEmpty();
        assertThat(GsiGame.of(GameBinding.SourceType.STEAM, null)).isEmpty();
    }

    @Test
    void lineCounts() {
        assertThat(GsiGame.CS2.lines()).hasSize(14);
        assertThat(GsiGame.DOTA2.lines()).hasSize(13);
    }
}
