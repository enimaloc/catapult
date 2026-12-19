package fr.enimaloc.catapult.service.gsi;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Lets a Counter-Strike 2 match end be announced once when two sources tell it (Game State Integration at once,
 * FACEIT a poll later): the second source to report the same score within {@link #WINDOW} is turned down. Only the
 * claims of the window are kept: older ones go on every call, so the memory stays bounded.
 */
@Component
public class RecentMatchEnds {

    /** Who reports a match end. */
    public enum Source {
        GSI, FACEIT
    }

    /** How long after a claim the same score from the other source is taken for the same match. */
    public static final Duration WINDOW = Duration.ofMinutes(15);

    private static final Pattern SCORE = Pattern.compile("^\\s*(\\d{1,3})\\s*[-/:]\\s*(\\d{1,3})\\s*$");

    private record Claim(Source source, int won, int lost, Instant at) {
    }

    private final Map<UUID, List<Claim>> claims = new HashMap<>();

    /**
     * Whether {@code source} may announce this end: true when the other source has not claimed the same score within
     * {@link #WINDOW} (the claim is then recorded), false when it has (nothing is recorded).
     */
    public synchronized boolean claim(Source source, UUID userId, int roundsWon, int roundsLost, Instant at) {
        Instant oldest = at.minus(WINDOW);
        claims.values().forEach(list -> list.removeIf(claim -> claim.at().isBefore(oldest)));
        claims.values().removeIf(List::isEmpty);
        List<Claim> mine = claims.computeIfAbsent(userId, id -> new ArrayList<>());
        boolean taken = mine.stream().anyMatch(claim -> claim.source() != source && claim.won() == roundsWon
                && claim.lost() == roundsLost);
        if (!taken) {
            mine.add(new Claim(source, roundsWon, roundsLost, at));
        }
        return !taken;
    }

    /**
     * {@link #claim} from a score text ({@code 13-9}, the member's side first); a score that cannot be read (or
     * none) is not deduplicated: the end may go out.
     */
    public boolean claim(Source source, UUID userId, Object score, Instant at) {
        if (!(score instanceof String text)) {
            return true;
        }
        Matcher m = SCORE.matcher(text);
        return !m.matches() || claim(source, userId, Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), at);
    }
}
