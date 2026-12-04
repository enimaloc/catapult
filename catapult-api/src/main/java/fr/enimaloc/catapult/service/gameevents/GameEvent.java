package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;

import java.math.BigDecimal;

/** What changed between two readings of a provider. */
public sealed interface GameEvent {

    ProviderKey provider();

    record AchievementUnlocked(ProviderKey provider, Achievement achievement) implements GameEvent {
    }

    record StatChanged(ProviderKey provider, String key, StatValue before, StatValue after) implements GameEvent {
    }

    record ThresholdCrossed(ProviderKey provider, String key, StatValue before, StatValue after, BigDecimal threshold,
                            RuleSpec.Direction direction) implements GameEvent {
    }
}
