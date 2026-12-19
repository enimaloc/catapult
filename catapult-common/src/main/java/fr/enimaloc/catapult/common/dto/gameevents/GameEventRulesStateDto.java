package fr.enimaloc.catapult.common.dto.gameevents;

import java.util.List;

/** A game card's rules, the stats they can follow and how many a card may hold. */
public record GameEventRulesStateDto(List<GameEventRuleDto> rules, List<GameEventStatOptionDto> options, int limit) {
}
