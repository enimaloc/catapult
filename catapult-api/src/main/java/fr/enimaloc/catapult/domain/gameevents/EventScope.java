package fr.enimaloc.catapult.domain.gameevents;

/** What a line applies to: one game card, every game, or the games whose card is incomplete. */
public enum EventScope {
    BINDING, ALL_GAMES, INCOMPLETE
}
