package fr.enimaloc.catapult.repository.template;

import fr.enimaloc.catapult.domain.template.StreamTemplateState;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * The writes are single PostgreSQL upserts: a channel update and a category applied for the same channel may arrive
 * together, each must keep its own columns without reading the row first. Each runs in its own transaction: a failed
 * write must never mark the caller's transaction (a binding being applied) rollback-only. The persistence context
 * is neither flushed nor cleared: the entities the caller holds are none of the row's, whose readers go through a
 * native read kept one second at most ({@code StreamTemplateStates}).
 */
public interface StreamTemplateStateRepository extends JpaRepository<StreamTemplateState, UUID> {

    /**
     * Twitch reported the channel updated: title, category and mature are set. On another category than the one
     * kept, the game is the category's name and the binding's flags go back to unknown; on the same one they stay.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying
    @Query(value = """
            INSERT INTO stream_template_state (user_id, game_name, category_id, category, title, mature, updated_at)
            VALUES (:userId, :category, :categoryId, :category, :title, :mature, :now)
            ON CONFLICT (user_id) DO UPDATE SET
                game_name = CASE WHEN stream_template_state.category_id IS DISTINCT FROM EXCLUDED.category_id
                                 THEN EXCLUDED.game_name ELSE stream_template_state.game_name END,
                is_custom = CASE WHEN stream_template_state.category_id IS DISTINCT FROM EXCLUDED.category_id
                                 THEN FALSE ELSE stream_template_state.is_custom END,
                is_incomplete = CASE WHEN stream_template_state.category_id IS DISTINCT FROM EXCLUDED.category_id
                                 THEN FALSE ELSE stream_template_state.is_incomplete END,
                has_tw = CASE WHEN stream_template_state.category_id IS DISTINCT FROM EXCLUDED.category_id
                                 THEN FALSE ELSE stream_template_state.has_tw END,
                is_no_game = CASE WHEN stream_template_state.category_id IS DISTINCT FROM EXCLUDED.category_id
                                 THEN FALSE ELSE stream_template_state.is_no_game END,
                category_id = EXCLUDED.category_id,
                category = EXCLUDED.category,
                title = EXCLUDED.title,
                mature = EXCLUDED.mature,
                updated_at = EXCLUDED.updated_at
            """, nativeQuery = true)
    void upsertChannelUpdate(@Param("userId") UUID userId, @Param("title") String title,
                             @Param("categoryId") String categoryId, @Param("category") String category,
                             @Param("mature") boolean mature, @Param("now") Instant now);

    /** Catapult applied a category: game, category and every flag are set, the title is left as it is. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    @Modifying
    @Query(value = """
            INSERT INTO stream_template_state (user_id, game_name, category_id, category, mature, is_custom,
                                               is_incomplete, has_tw, is_no_game, updated_at)
            VALUES (:userId, :gameName, :categoryId, :category, :mature, :custom, :incomplete, :tw, :noGame, :now)
            ON CONFLICT (user_id) DO UPDATE SET
                game_name = EXCLUDED.game_name,
                category_id = EXCLUDED.category_id,
                category = EXCLUDED.category,
                mature = EXCLUDED.mature,
                is_custom = EXCLUDED.is_custom,
                is_incomplete = EXCLUDED.is_incomplete,
                has_tw = EXCLUDED.has_tw,
                is_no_game = EXCLUDED.is_no_game,
                updated_at = EXCLUDED.updated_at
            """, nativeQuery = true)
    void upsertCategoryApplied(@Param("userId") UUID userId, @Param("gameName") String gameName,
                               @Param("categoryId") String categoryId, @Param("category") String category,
                               @Param("mature") boolean mature, @Param("custom") boolean custom,
                               @Param("incomplete") boolean incomplete, @Param("tw") boolean tw,
                               @Param("noGame") boolean noGame, @Param("now") Instant now);
}
