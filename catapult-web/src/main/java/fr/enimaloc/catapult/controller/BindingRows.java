package fr.enimaloc.catapult.controller;

import fr.enimaloc.catapult.common.dto.channel.BindingDto;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The rows of a page of bindings, as the overview lists them: a game variant's binding (Battle.net
 * {@code WoW:Forever}) right under its parent game's, or under a ghost of the parent when the page doesn't hold its
 * binding (none, filtered out, or on another page). The page's order is kept otherwise.
 */
public final class BindingRows {

    /**
     * A row: a binding ({@code child} when it is a variant listed under its parent), or the ghost of a parent game
     * ({@code binding} null), which names the game and offers nothing; {@code parentBound} when the channel has a
     * binding of that game all the same (filtered out, or on another page).
     */
    public record Row(BindingDto binding, String ghostName, String sourceType, boolean child, boolean parentBound) {
        static Row of(BindingDto binding, boolean child) {
            return new Row(binding, null, binding.sourceType(), child, false);
        }

        static Row ghost(BindingDto variant) {
            return new Row(null, variant.parentName(), variant.sourceType(), false, variant.parentBindingId() != null);
        }
    }

    private BindingRows() {
    }

    public static List<Row> of(List<BindingDto> page) {
        Set<String> onPage = page.stream().map(BindingDto::id).collect(Collectors.toSet());
        Map<String, List<BindingDto>> byParent = new LinkedHashMap<>();
        Map<String, List<BindingDto>> orphansByGame = new LinkedHashMap<>();
        for (BindingDto binding : page) {
            if (binding.parentName() == null) continue;
            if (binding.parentBindingId() != null && onPage.contains(binding.parentBindingId())) {
                byParent.computeIfAbsent(binding.parentBindingId(), id -> new ArrayList<>()).add(binding);
            } else {
                orphansByGame.computeIfAbsent(gameKey(binding), key -> new ArrayList<>()).add(binding);
            }
        }
        List<Row> rows = new ArrayList<>();
        for (BindingDto binding : page) {
            if (binding.parentName() == null) {
                rows.add(Row.of(binding, false));
                byParent.getOrDefault(binding.id(), List.of()).forEach(variant -> rows.add(Row.of(variant, true)));
            } else {
                // A ghost and its variants, at the place of the first of them
                List<BindingDto> orphans = orphansByGame.remove(gameKey(binding));
                if (orphans == null) continue;
                rows.add(Row.ghost(binding));
                orphans.forEach(variant -> rows.add(Row.of(variant, true)));
            }
        }
        return rows;
    }

    private static String gameKey(BindingDto variant) {
        return variant.sourceType() + "\n" + variant.parentName();
    }
}
