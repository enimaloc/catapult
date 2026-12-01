package fr.enimaloc.catapult.domain.binding;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GameBindingParentTest {

    private static GameBinding of(GameBinding.SourceType type, String sourceId) {
        GameBinding binding = new GameBinding();
        binding.setSourceType(type);
        binding.setSourceId(sourceId);
        return binding;
    }

    @Test
    void parentSourceId_isTheFourccOfABattleNetVariant() {
        assertThat(of(GameBinding.SourceType.BATTLENET, "WoW:Forever").parentSourceId()).isEqualTo("WoW");
    }

    @Test
    void parentSourceId_isNullForAGameThatIsNoVariant() {
        assertThat(of(GameBinding.SourceType.BATTLENET, "WoW").parentSourceId()).isNull();
        assertThat(of(GameBinding.SourceType.BATTLENET, "WoW:").parentSourceId()).isNull();
        assertThat(of(GameBinding.SourceType.BATTLENET, ":x").parentSourceId()).isNull();
        assertThat(of(GameBinding.SourceType.BATTLENET, null).parentSourceId()).isNull();
        assertThat(of(GameBinding.SourceType.MINECRAFT, "play.example.net:25565").parentSourceId()).isNull();
    }
}
