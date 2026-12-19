package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.service.enrichment.supercell.SupercellClient;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellGame;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellModels.Brawler;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellModels.BsPlayer;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellModels.Card;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellModels.CocPlayer;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellModels.CrPlayer;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellModels.Group;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellModels.Hero;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellModels.SupercellPlayer;
import fr.enimaloc.catapult.service.enrichment.supercell.SupercellNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;

/**
 * Supercell in the mock profile: every tag is a player of every game (named after the tag) except {@code #000},
 * which no game knows. The Clash of Clans player has town hall 16 and 5 200 trophies, the Clash Royale one 7 400
 * trophies in Legendary Arena, the Brawl Stars one 31 000 trophies and 2 400 3v3 victories.
 * Its trophies then move with a simulated match every 10 minutes (see {@link SimulatedMatches}).
 */
@Primary
@Component
@ConditionalOnBooleanProperty(name = "catapult.simulation.enabled")
public class SimulatedSupercellClient implements SupercellClient {

    static final String UNKNOWN = "#000";


    private final SimulatedMatches matches;

    @Autowired
    public SimulatedSupercellClient() {
        this(Clock.systemUTC());
    }

    SimulatedSupercellClient(Clock clock) {
        this.matches = new SimulatedMatches(clock);
    }
    @Override
    public SupercellPlayer player(SupercellGame game, String tag) {
        if (UNKNOWN.equals(tag)) {
            throw new SupercellNotFoundException("simulated: no such player");
        }
        String name = "Chief " + tag.substring(1);
        return switch (game) {
            case CLASH_OF_CLANS -> new SupercellPlayer(tag, name, new CocPlayer(16, 3, 240, matches.rating(5200, 30, 20), Math.max(5600, matches.rating(5200, 30, 20)), 1800, 412,
                    37, 10, 3900, "Legend League", null, new Group("#2PP", "Catapult"),
                    List.of(new Hero("Barbarian King", 90, 95, "home"), new Hero("Archer Queen", 92, 95, "home"))),
                    null, null);
            case CLASH_ROYALE -> new SupercellPlayer(tag, name, null, new CrPlayer(60, matches.rating(7400, 30, 28), Math.max(7600, matches.rating(7400, 30, 28)),
                    3100 + matches.won(), 2200 + matches.lost(), 900,
                    5600, "Legendary Arena", 4, new Group("#2PP", "Catapult"),
                    List.of(new Card("Hog Rider", 14, 15), new Card("Musketeer", 13, 15))), null);
            case BRAWL_STARS -> new SupercellPlayer(tag, name, null, null, new BsPlayer(180, matches.rating(31000, 8, 4),
                    Math.max(31500, matches.rating(31000, 8, 4)), 2400 + matches.won(), 800,
                    300, new Group("#2PP", "Catapult"), List.of(new Brawler("SHELLY", 11, 30, 900, 1000))));
        };
    }
}
