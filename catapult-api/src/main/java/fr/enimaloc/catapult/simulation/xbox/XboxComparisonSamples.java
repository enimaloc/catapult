package fr.enimaloc.catapult.simulation.xbox;

import fr.enimaloc.catapult.service.xbox.XboxPresenceSourceListener;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What each account borrowing an Xbox link detected, one sample per detection cycle, kept in a JSON Lines file next
 * to the simulation's state so a comparison survives a restart. Samples older than {@link #KEPT} are dropped when the
 * file is loaded. Also hears which source the real getter read the presence from during the cycle.
 */
@Slf4j
public class XboxComparisonSamples implements XboxPresenceSourceListener {

    static final Duration KEPT = Duration.ofDays(14);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    /**
     * @param gameId the detected game's id, null for none
     * @param source where the presence was read from ({@code rest}, {@code rta-richpresence}...), or
     *               {@code unavailable} when the cycle was skipped
     */
    public record Sample(Instant at, UUID accountId, String variant, @Nullable String gameId,
                         @Nullable String gameName, String source) {}

    private final Path file;
    private final Clock clock;
    private final List<Sample> samples = new ArrayList<>();
    private final Map<UUID, String> lastSources = new ConcurrentHashMap<>();

    public XboxComparisonSamples(Path file, Clock clock) {
        this.file = file;
        this.clock = clock;
        load();
    }

    @Override
    public void onSource(UUID userId, String source) {
        lastSources.put(userId, source);
    }

    /** The source the account's last cycle read from, forgotten once taken; {@code unknown} when none was heard. */
    public String takeSource(UUID accountId) {
        String source = lastSources.remove(accountId);
        return source == null ? "unknown" : source;
    }

    public synchronized void record(Sample sample) {
        samples.add(sample);
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, JSON.writeValueAsString(sample) + "\n", StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not write an Xbox comparison sample to {}: {}", file, e.toString());
        }
    }

    /** The samples taken in {@code [from, to]}, oldest first. */
    public synchronized List<Sample> between(Instant from, Instant to) {
        return samples.stream()
            .filter(sample -> !sample.at().isBefore(from) && !sample.at().isAfter(to))
            .sorted(java.util.Comparator.comparing(Sample::at))
            .toList();
    }

    private void load() {
        if (!Files.isRegularFile(file)) {
            return;
        }
        Instant oldest = clock.instant().minus(KEPT);
        List<String> kept = new ArrayList<>();
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.isBlank()) {
                    continue;
                }
                try {
                    Sample sample = JSON.readValue(line, Sample.class);
                    if (sample.at() != null && !sample.at().isBefore(oldest)) {
                        samples.add(sample);
                        kept.add(line);
                    }
                } catch (RuntimeException e) {
                    log.debug("Skipping an unreadable Xbox comparison sample");
                }
            }
            Files.write(file, kept, StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("Could not read the Xbox comparison samples {}: {}", file, e.toString());
        }
    }
}
