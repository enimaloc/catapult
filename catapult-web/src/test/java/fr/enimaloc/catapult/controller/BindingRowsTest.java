package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.channel.BindingDto;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class BindingRowsTest {

    private static BindingDto binding(String id, String name, String parentName, String parentBindingId) {
        return new BindingDto(id, "AUTO", "BATTLENET", name, null, null, false, true, Set.of(), true, false,
                Set.of(), null, List.of(), null, parentName, parentBindingId);
    }

    private static List<String> shape(List<BindingRows.Row> rows) {
        return rows.stream().map(r -> r.binding() == null ? "ghost:" + r.ghostName() + ":" + r.sourceType()
                : (r.child() ? "  " : "") + r.binding().sourceName()).toList();
    }

    @Test
    void aVariantFollowsItsParent() {
        var rows = BindingRows.of(List.of(binding("f", "WoW: Forever", "World of Warcraft", "w"),
                binding("h", "Hearthstone", null, null), binding("w", "World of Warcraft", null, null)));

        assertThat(shape(rows)).containsExactly("Hearthstone", "World of Warcraft", "  WoW: Forever");
    }

    @Test
    void aVariantWithoutItsParentGetsAGhost() {
        var rows = BindingRows.of(List.of(binding("f", "WoW: Forever", "World of Warcraft", null)));

        assertThat(shape(rows)).containsExactly("ghost:World of Warcraft:BATTLENET", "  WoW: Forever");
    }

    @Test
    void aParentOnAnotherPageIsAGhostToo() {
        var rows = BindingRows.of(List.of(binding("h", "Hearthstone", null, null),
                binding("f", "WoW: Forever", "World of Warcraft", "elsewhere")));

        assertThat(shape(rows)).containsExactly("Hearthstone", "ghost:World of Warcraft:BATTLENET", "  WoW: Forever");
    }

    @Test
    void aGhostTellsWhetherTheParentGameHasABindingElsewhere() {
        assertThat(BindingRows.of(List.of(binding("f", "WoW: Forever", "World of Warcraft", null))).getFirst()
                .parentBound()).isFalse();
        assertThat(BindingRows.of(List.of(binding("f", "WoW: Forever", "World of Warcraft", "elsewhere"))).getFirst()
                .parentBound()).isTrue();
    }

    @Test
    void twoOrphanVariantsShareOneGhost() {
        var rows = BindingRows.of(List.of(binding("f", "WoW: Forever", "World of Warcraft", null),
                binding("h", "Hearthstone", null, null), binding("c", "WoW: Classic", "World of Warcraft", null)));

        assertThat(shape(rows)).containsExactly("ghost:World of Warcraft:BATTLENET", "  WoW: Forever",
                "  WoW: Classic", "Hearthstone");
    }

    @Test
    void bindingsWithoutVariantsStayAsTheyAre() {
        var rows = BindingRows.of(List.of(binding("a", "Doom", null, null), binding("b", "Valheim", null, null)));

        assertThat(shape(rows)).containsExactly("Doom", "Valheim");
    }
}
