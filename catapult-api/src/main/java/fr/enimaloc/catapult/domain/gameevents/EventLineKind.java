package fr.enimaloc.catapult.domain.gameevents;

/** The kind of event a line routes; {@link #RULE} is one stat rule of a game card (its line carries the rule). */
public enum EventLineKind {
    MATCH_ENDED, ACHIEVEMENTS, NOTABLE_STATS, RULE
}
