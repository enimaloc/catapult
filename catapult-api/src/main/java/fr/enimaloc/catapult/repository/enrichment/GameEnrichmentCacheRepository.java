package fr.enimaloc.catapult.repository.enrichment;

import fr.enimaloc.catapult.domain.enrichment.GameEnrichmentCacheEntry;
import fr.enimaloc.catapult.domain.enrichment.GameEnrichmentCacheKey;
import fr.enimaloc.catapult.domain.enrichment.GameEnrichmentCacheRow;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Optional;

public interface GameEnrichmentCacheRepository extends JpaRepository<GameEnrichmentCacheEntry, GameEnrichmentCacheKey> {

    Optional<GameEnrichmentCacheEntry> findBySourceAndLookupKey(String source, String lookupKey);

    /** Removes the entries of {@code sources} whose key is exactly {@code exactKey} or starts with {@code prefix}. */
    @Transactional
    @Modifying
    @Query("delete from GameEnrichmentCacheEntry e where e.source in :sources "
            + "and (e.lookupKey = :exactKey or e.lookupKey like :prefix)")
    int deleteByKeyOfSources(@Param("sources") Collection<String> sources, @Param("exactKey") String exactKey,
                             @Param("prefix") String prefix);

    /**
     * The entries, without their payload, whose source or key matches {@code pattern} (a lowercase {@code LIKE}
     * pattern, {@code %} for all), by source then key.
     */
    @Query(value = "select new fr.enimaloc.catapult.domain.enrichment.GameEnrichmentCacheRow(e.source, e.lookupKey, "
            + "e.fetchedAt, case when e.payload is null then true else false end) from GameEnrichmentCacheEntry e "
            + "where lower(e.source) like :pattern or lower(e.lookupKey) like :pattern order by e.source, e.lookupKey",
            countQuery = "select count(e) from GameEnrichmentCacheEntry e "
                    + "where lower(e.source) like :pattern or lower(e.lookupKey) like :pattern")
    Page<GameEnrichmentCacheRow> findRows(@Param("pattern") String pattern, Pageable pageable);
}
