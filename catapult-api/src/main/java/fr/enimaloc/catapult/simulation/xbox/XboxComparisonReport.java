package fr.enimaloc.catapult.simulation.xbox;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Compares the Xbox presence variants over the same real activity: the comparison accounts all read the same member,
 * so a game starting, ending or changing is one change each variant sees, sooner or later. There is no ground truth:
 * each change is timed against the first variant that saw it.
 */
public final class XboxComparisonReport {

    /** Past this, a variant is counted as never having seen a change (its lag is null). */
    static final Duration WINDOW = Duration.ofMinutes(15);
    /** A game lost then found again within this is a flap. */
    static final Duration FLAP = Duration.ofMinutes(5);

    private XboxComparisonReport() {
    }

    /**
     * One change of the member's game: {@code start} (no game → a game), {@code end} (a game → none) or
     * {@code switch} (one game → another, {@code gameId} being the new one). {@code lagSecondsByVariant} has every
     * variant compared: 0 for the first to see it, null for one that did not see it within {@link #WINDOW}.
     */
    public record Transition(Instant firstSeen, String kind, String gameId, Map<String, Long> lagSecondsByVariant) {}

    /**
     * @param flaps           games lost then found again within {@link #FLAP}
     * @param overhangSeconds how long, in all, the variant still showed a game another variant had already ended
     *                        (capped at {@link #WINDOW} per end)
     * @param unavailable     cycles skipped (throttled, 503, paused)
     */
    public record VariantStats(int flaps, long overhangSeconds, int unavailable) {}

    /** Cycles that read nothing: Xbox unreachable, or a title it could not name. */
    private static final java.util.Set<String> SKIPPED = java.util.Set.of("unavailable", "unidentified");

    public record Report(String referenceVariant, Map<String, VariantStats> byVariant, List<Transition> transitions) {}

    private record Change(Instant at, String variant, String kind, String gameId) {}

    private static final class Open {
        final Instant firstSeen;
        final String kind;
        final String gameId;
        final Map<String, Long> lags = new HashMap<>();

        Open(Instant firstSeen, String kind, String gameId) {
            this.firstSeen = firstSeen;
            this.kind = kind;
            this.gameId = gameId;
        }
    }

    /** The report over {@code samples}; {@code referenceVariant} is the one the others are read against. */
    public static Report of(List<XboxComparisonSamples.Sample> samples, String referenceVariant) {
        Map<String, List<XboxComparisonSamples.Sample>> byVariant = new TreeMap<>();
        Map<String, Integer> unavailable = new HashMap<>();
        for (XboxComparisonSamples.Sample sample : samples) {
            byVariant.computeIfAbsent(sample.variant(), v -> new ArrayList<>());
            if (SKIPPED.contains(sample.source())) {
                unavailable.merge(sample.variant(), 1, Integer::sum);
            } else {
                byVariant.get(sample.variant()).add(sample);
            }
        }

        List<Change> changes = new ArrayList<>();
        Map<String, Integer> flaps = new HashMap<>();
        byVariant.forEach((variant, list) -> {
            list.sort(Comparator.comparing(XboxComparisonSamples.Sample::at));
            String previous = null;
            boolean first = true;
            Instant lastEnd = null;
            String lastEndedGame = null;
            for (XboxComparisonSamples.Sample sample : list) {
                String game = sample.gameId();
                if (!first && !Objects.equals(previous, game)) {
                    String kind = previous == null ? "start" : game == null ? "end" : "switch";
                    changes.add(new Change(sample.at(), variant, kind, game == null ? previous : game));
                    if (game != null && game.equals(lastEndedGame) && lastEnd != null
                            && Duration.between(lastEnd, sample.at()).compareTo(FLAP) <= 0) {
                        flaps.merge(variant, 1, Integer::sum);
                        lastEndedGame = null;
                    }
                    if (game == null) {
                        lastEnd = sample.at();
                        lastEndedGame = previous;
                    }
                }
                previous = game;
                first = false;
            }
        });
        changes.sort(Comparator.comparing(Change::at));

        // Each variant's change joins the latest same change it has not joined yet, unless a different change came
        // after it: then the variant missed that one (a whole short session, say) and this change opens a new one
        List<Open> open = new ArrayList<>();
        Map<String, Instant> lastChangeOf = new HashMap<>();
        for (Change change : changes) {
            Instant since = lastChangeOf.getOrDefault(change.variant(), Instant.MIN);
            Open joined = null;
            for (int i = open.size() - 1; i >= 0; i--) {
                Open t = open.get(i);
                if (!t.kind.equals(change.kind()) || !t.gameId.equals(change.gameId())) {
                    break;
                }
                if (!t.lags.containsKey(change.variant()) && !t.firstSeen.isBefore(since)) {
                    joined = t;
                    break;
                }
            }
            if (joined == null) {
                joined = new Open(change.at(), change.kind(), change.gameId());
                open.add(joined);
            }
            long lag = Duration.between(joined.firstSeen, change.at()).toSeconds();
            joined.lags.put(change.variant(), lag);
            lastChangeOf.put(change.variant(), change.at());
        }

        Map<String, Long> overhang = new HashMap<>();
        List<Transition> transitions = new ArrayList<>();
        for (Open t : open) {
            Map<String, Long> lags = new LinkedHashMap<>();
            for (String variant : byVariant.keySet()) {
                Long lag = t.lags.get(variant);
                boolean inTime = lag != null && lag <= WINDOW.toSeconds();
                lags.put(variant, inTime ? lag : null);
                // Only a variant still showing the game when it first ended showed it too long
                if (t.kind.equals("end") && (lag != null || t.gameId.equals(gameAt(byVariant.get(variant), t.firstSeen)))) {
                    overhang.merge(variant, inTime ? lag : WINDOW.toSeconds(), Long::sum);
                }
            }
            transitions.add(new Transition(t.firstSeen, t.kind, t.gameId, lags));
        }
        // A late change a variant saw alone, past the window, is not a change of its own
        transitions.removeIf(t -> t.lagSecondsByVariant().values().stream().allMatch(Objects::isNull));

        Map<String, VariantStats> stats = new LinkedHashMap<>();
        for (String variant : byVariant.keySet()) {
            stats.put(variant, new VariantStats(flaps.getOrDefault(variant, 0), overhang.getOrDefault(variant, 0L),
                unavailable.getOrDefault(variant, 0)));
        }
        return new Report(referenceVariant, stats, transitions);
    }

    /** The game {@code samples} (oldest first) showed at {@code at}; null for none or before the first sample. */
    private static String gameAt(List<XboxComparisonSamples.Sample> samples, Instant at) {
        String game = null;
        for (XboxComparisonSamples.Sample sample : samples) {
            if (sample.at().isAfter(at)) {
                break;
            }
            game = sample.gameId();
        }
        return game;
    }
}
