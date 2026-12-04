package fr.enimaloc.catapult.service.gameevents;

import fr.enimaloc.catapult.getter.DetectedGame;
import fr.enimaloc.catapult.service.gameevents.readers.PublisherReaders;
import fr.enimaloc.catapult.service.igdb.IgdbService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** The providers whose achievements and stats follow a game, after where it was detected (see {@link StatsReader#covers}). */
@Slf4j
@Component
public class GameEventSources {

    private final List<StatsReader> readers;
    private final IgdbService igdb;

    @Autowired
    public GameEventSources(List<StatsReader> platformReaders, PublisherReaders publisherReaders, IgdbService igdb) {
        List<StatsReader> all = new ArrayList<>(platformReaders);
        all.addAll(publisherReaders.all());
        this.readers = List.copyOf(all);
        this.igdb = igdb;
    }

    /** The providers that cover {@code game}; without its IGDB id, only those that need none. */
    public Set<ProviderKey> covering(DetectedGame game) {
        String igdbId = null;
        try {
            igdbId = igdb.resolveDetected(game.getSourceType(), game.getSourceId(), game.getSourceName())
                    .map(IgdbService.IgdbGame::id).orElse(null);
        } catch (RuntimeException e) {
            log.debug("Game events: IGDB id of {} not found ({})", game.getSourceId(), e.getClass().getSimpleName());
        }
        Set<ProviderKey> covering = EnumSet.noneOf(ProviderKey.class);
        for (StatsReader reader : readers) {
            if (reader.covers(game, igdbId)) {
                covering.add(reader.provider());
            }
        }
        return covering;
    }
}
