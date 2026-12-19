package fr.enimaloc.catapult.repository.stream;

import fr.enimaloc.catapult.domain.stream.WatchedRaider;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

public interface WatchedRaiderRepository extends JpaRepository<WatchedRaider, String> {

    /**
     * Starts watching a channel until {@code until}, or refreshes it: the name is updated and the expiry only ever
     * moves forward. Native PostgreSQL upsert, atomic when two raids arrive together.
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            INSERT INTO watched_raider (twitch_id, login, display_name, watch_until, created_at)
            VALUES (:twitchId, :login, :displayName, :until, :now)
            ON CONFLICT (twitch_id) DO UPDATE SET
                login = EXCLUDED.login,
                display_name = EXCLUDED.display_name,
                watch_until = GREATEST(watched_raider.watch_until, EXCLUDED.watch_until)""", nativeQuery = true)
    void watch(@Param("twitchId") String twitchId, @Param("login") String login,
               @Param("displayName") String displayName, @Param("until") Instant until, @Param("now") Instant now);

    List<WatchedRaider> findByWatchUntilAfter(Instant now);

    /** Deletes the channels whose watch has expired; their periods go with them (ON DELETE CASCADE). */
    @Transactional
    @Modifying
    @Query("delete from WatchedRaider w where w.watchUntil < :now")
    int deleteByWatchUntilBefore(@Param("now") Instant now);
}
