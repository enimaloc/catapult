package fr.enimaloc.catapult.service.gameevents;

import java.math.BigDecimal;

/**
 * A member's rule on a stat of a game: without a threshold, every change of it is sent; with one, crossing it in
 * {@code direction} is.
 */
public record RuleSpec(ProviderKey provider, String statKey, BigDecimal threshold, Direction direction) {

    public enum Direction { UP, DOWN }

    public boolean hasThreshold() {
        return threshold != null && direction != null;
    }
}
