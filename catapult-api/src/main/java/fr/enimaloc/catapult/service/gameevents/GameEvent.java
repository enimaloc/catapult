package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;

import java.math.BigDecimal;
import java.util.Set;

/** What changed between two readings of a provider, with the card lines it comes from. */
public sealed interface GameEvent {

    ProviderKey provider();

    /** The lines that produced it: it goes to the union of their destinations. */
    Set<Origin> origins();

    record AchievementUnlocked(ProviderKey provider, Achievement achievement) implements GameEvent {

        @Override
        public Set<Origin> origins() {
            return Set.of(Origin.ACHIEVEMENTS);
        }
    }

    /** A stat both notable and followed by a rule without threshold is one event with both origins. */
    record StatChanged(ProviderKey provider, String key, StatValue before, StatValue after, Set<Origin> origins)
            implements GameEvent {

        public StatChanged {
            origins = Set.copyOf(origins);
        }
    }

    /** The same threshold on a variant and its parent card is one event with both rules. */
    record ThresholdCrossed(ProviderKey provider, String key, StatValue before, StatValue after, BigDecimal threshold,
                            RuleSpec.Direction direction, Set<Origin> origins) implements GameEvent {

        public ThresholdCrossed {
            origins = Set.copyOf(origins);
        }
    }
}
