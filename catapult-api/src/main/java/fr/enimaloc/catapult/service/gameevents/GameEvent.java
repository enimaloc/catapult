package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.gameevents.EventLineKind;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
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

    /** A match finished during the session, from the card's match line. */
    record MatchEnded(ProviderKey provider, Match match, Set<Origin> origins) implements GameEvent {

        public MatchEnded {
            origins = Set.copyOf(origins);
        }

        public MatchEnded(ProviderKey provider, Match match) {
            this(provider, match, Set.of(Origin.MATCH_ENDED));
        }
    }

    /**
     * A live event read from the game while it is played: {@code summary} is its French sentence, {@code detail} its
     * flat fields (camelCase keys, each a {{VARIABLE}}: {@code roundKill} is {{ROUND_KILL}}). Its line is the one
     * named after its type.
     */
    record LiveEvent(ProviderKey provider, OutboundEventType type, String summary, Map<String, Object> detail)
            implements GameEvent {

        public LiveEvent {
            if (!type.live()) {
                throw new IllegalArgumentException("Not a live event type: " + type);
            }
            // a detail may hold nulls (a field the game did not send): Map.copyOf would refuse them
            detail = detail == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(detail));
        }

        @Override
        public Set<Origin> origins() {
            return Set.of(new Origin(EventLineKind.of(type), null));
        }
    }
}
