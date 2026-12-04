package fr.enimaloc.catapult.service.enrichment.steamstats;

import fr.enimaloc.catapult.service.enrichment.steamstats.PersonalStats.Achievement;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * A reading of a member's Steam game straight from Steam, for the game events: the achievements unlocked (in the
 * schema's order) and the per-game stats asked, with the names the schema gives them.
 */
public record SteamFresh(List<Achievement> unlocked, Map<String, BigDecimal> stats, Map<String, String> statNames) {
}
