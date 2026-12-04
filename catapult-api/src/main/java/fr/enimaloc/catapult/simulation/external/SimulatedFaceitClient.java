package fr.enimaloc.catapult.simulation.external;

import fr.enimaloc.catapult.service.enrichment.faceit.FaceitClient;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitModels.GameProfile;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitModels.LastMatch;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitModels.Lifetime;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitModels.Player;
import fr.enimaloc.catapult.service.enrichment.faceit.FaceitNotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * FACEIT in the mock profile: the nickname {@code Catapult} (any case) is a level 8 Counter-Strike 2 player at
 * 1 850 Elo whose last match was a 13 / 9 win on Mirage; any other nickname is unknown. The calls still need a key in
 * the pool (the source is off without one), but none leaves the process. Its Elo then moves with a simulated
 * match every 10 minutes (see {@link SimulatedMatches}).
 */
@Primary
@Component
@ConditionalOnBooleanProperty(name = "catapult.simulation.enabled")
public class SimulatedFaceitClient implements FaceitClient {

    static final String NICKNAME = "Catapult";
    static final String PLAYER_ID = "00000000-0000-4000-8000-00000000fac1";

    private final SimulatedMatches matches;

    @Autowired
    public SimulatedFaceitClient() {
        this(Clock.systemUTC());
    }

    SimulatedFaceitClient(Clock clock) {
        this.matches = new SimulatedMatches(clock);
    }

    @Override
    public Player playerByNickname(String nickname) {
        if (nickname == null || !NICKNAME.toLowerCase(Locale.ROOT).equals(nickname.toLowerCase(Locale.ROOT))) {
            throw new FaceitNotFoundException("simulated: unknown nickname");
        }
        return player();
    }

    @Override
    public Player player(String playerId) {
        if (!PLAYER_ID.equals(playerId)) {
            throw new FaceitNotFoundException("simulated: unknown player");
        }
        return player();
    }

    private Player player() {
        return new Player(PLAYER_ID, NICKNAME, "https://example.invalid/faceit/catapult.png", "fr",
                "https://www.faceit.com/{lang}/players/" + NICKNAME, new GameProfile(level(elo()), elo(), "EU"));
    }

    /** 1 850 at start, +25 a win, -20 a loss. */
    private int elo() {
        return matches.rating(1850, 25, 20);
    }

    /** Level 8 from 1 700 to 2 000 Elo, 9 up to 2 150, 10 above, 7 below 1 700. */
    private static int level(int elo) {
        if (elo > 2150) {
            return 10;
        }
        if (elo > 2000) {
            return 9;
        }
        return elo >= 1700 ? 8 : 7;
    }

    @Override
    public Lifetime lifetime(String playerId, String game) {
        player(playerId);
        return new Lifetime(420, 231, 55, 1.12, 48, 2, 9, List.of(true, true, false, true, false));
    }

    @Override
    public Optional<LastMatch> lastMatch(String playerId, String game) {
        player(playerId);
        return Optional.of(new LastMatch("1-00000000-0000-4000-8000-000000000001", "de_mirage", "13 / 9", true, 21,
                15, 1.4, Instant.now().minusSeconds(1800)));
    }
}
