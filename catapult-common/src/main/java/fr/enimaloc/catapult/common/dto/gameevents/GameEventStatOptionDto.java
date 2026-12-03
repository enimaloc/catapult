package fr.enimaloc.catapult.common.dto.gameevents;

/** A stat a rule can follow, by provider; a threshold applies only to a {@code numeric} one. */
public record GameEventStatOptionDto(String provider, String statKey, String label, boolean numeric) {
}
