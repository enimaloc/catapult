package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.domain.binding.GameMapping;
import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.repository.binding.GameMappingRepository;
import fr.enimaloc.catapult.service.gameevents.readers.PublisherReaders;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * The providers a game's achievements and stats are read from: the admin's choice on the game's mapping when there
 * is one, else those whose reader covers the game after where it was detected (see {@link StatsReader#covers}).
 */
@Slf4j
@Component
public class GameEventSources {

    /** The providers of a game, and its IGDB id (null when unknown) that their readers resolve it with. */
    public record Coverage(String igdbId, Set<ProviderKey> providers) {
    }

    private final List<StatsReader> readers;
    private final IgdbService igdb;
    private final GameMappingRepository mappings;

    @Autowired
    public GameEventSources(List<StatsReader> platformReaders, PublisherReaders publisherReaders, IgdbService igdb,
                            GameMappingRepository mappings) {
        this(concat(platformReaders, publisherReaders.all()), igdb, mappings);
    }

    GameEventSources(List<StatsReader> readers, IgdbService igdb, GameMappingRepository mappings) {
        this.readers = List.copyOf(readers);
        this.igdb = igdb;
        this.mappings = mappings;
    }

    private static List<StatsReader> concat(List<StatsReader> first, List<StatsReader> second) {
        List<StatsReader> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    public Coverage coverage(DetectedGame game) {
        String igdbId = igdbId(game);
        Optional<GameMapping> chosen = game.getSourceId() == null ? Optional.empty()
                : mappings.findBySourceTypeAndSourceId(game.getSourceType(), game.getSourceId())
                        .filter(GameMapping::isEventProvidersOverridden);
        Set<ProviderKey> providers = EnumSet.noneOf(ProviderKey.class);
        if (chosen.isPresent()) {
            chosen.get().getEventProviders().forEach(wire -> ProviderKey.fromWire(wire).ifPresentOrElse(providers::add,
                    () -> log.debug("Game events: mapping of {} names an unknown source {}", game.getSourceId(), wire)));
            return new Coverage(igdbId, providers);
        }
        for (StatsReader reader : readers) {
            if (reader.covers(game, igdbId)) {
                providers.add(reader.provider());
            }
        }
        return new Coverage(igdbId, providers);
    }

    private String igdbId(DetectedGame game) {
        try {
            return igdb.resolveDetected(game.getSourceType(), game.getSourceId(), game.getSourceName())
                    .map(IgdbService.IgdbGame::id).orElse(null);
        } catch (RuntimeException e) {
            log.debug("Game events: IGDB id of {} not found ({})", game.getSourceId(), e.getClass().getSimpleName());
            return null;
        }
    }
}
