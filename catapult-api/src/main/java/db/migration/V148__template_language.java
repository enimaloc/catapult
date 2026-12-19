package db.migration;

import fr.enimaloc.catapult.common.template.LegacyTemplates;
import fr.enimaloc.catapult.common.template.TemplateCatalog;
import fr.enimaloc.catapult.common.template.TemplateScope;
import fr.enimaloc.catapult.event.outbound.OutboundEventType;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Converts the texts saved before the shared template language, once: stream titles (escaped where the new language
 * would read them otherwise), Twitchat payloads (old names renamed, every string and key) and Discord messages (the
 * same, for the events the webhook receives). Each text renders exactly as before; one that can't is left as it was
 * and logged, without its content. Runs once like any versioned migration: converting a text twice would escape it
 * twice.
 */
public class V148__template_language extends BaseJavaMigration {

    private static final Logger log = LoggerFactory.getLogger(V148__template_language.class);

    /** The longest title template, Discord message and Twitchat data the columns and the saves accept. */
    private static final int TITLE_MAX = 500;
    private static final int DISCORD_MAX = 2000;
    private static final int TWITCHAT_DATA_MAX = 32_768;
    /** A webhook subscribed to every event. */
    private static final String ALL_EVENTS = "*";

    @Override
    public void migrate(Context context) throws SQLException {
        Connection connection = context.getConnection();
        for (String column : List.of("title_template", "no_game_title", "incomplete_fallback_title")) {
            convert(connection, "user_settings", "user_id", column, null, (text, row, key) -> title(text));
        }
        convert(connection, "game_binding", "id", "title", null, (text, row, key) -> title(text));
        convert(connection, "custom_binding", "id", "title", null, (text, row, key) -> title(text));
        convert(connection, "twitchat_event_action", "id", "data_json", "event_type", V148__template_language::twitchat);
        convert(connection, "webhook", "id", "discord_content", "events", V148__template_language::discord);
    }

    /** What a text becomes, given its row's {@code context} column and key; empty when it stays as it is. */
    @FunctionalInterface
    private interface Conversion {
        Optional<String> apply(String text, String context, Object key);
    }

    private static void convert(Connection connection, String table, String id, String column, String contextColumn,
                                Conversion conversion) throws SQLException {
        String select = "SELECT " + id + ", " + column + (contextColumn == null ? "" : ", " + contextColumn)
                + " FROM " + table + " WHERE " + column + " LIKE '%{{%'";
        List<Object[]> updates = new ArrayList<>();
        int unconverted = 0;
        try (PreparedStatement statement = connection.prepareStatement(select);
             ResultSet rows = statement.executeQuery()) {
            while (rows.next()) {
                Object key = rows.getObject(1);
                String text = rows.getString(2);
                String context = contextColumn == null ? null : rows.getString(3);
                Optional<String> converted;
                String failure = null;
                try {
                    converted = conversion.apply(text, context, key);
                } catch (RuntimeException e) {
                    converted = Optional.empty();
                    // the kind of failure only: its message could quote the member's text
                    failure = e.getClass().getSimpleName();
                }
                if (converted.isEmpty()) {
                    unconverted++;
                    log.warn("Template language: {}.{} of {} {} left as it was ({})", table, column, id, key,
                            failure == null ? "its render couldn't be kept" : "its conversion failed: " + failure);
                } else if (!converted.get().equals(text)) {
                    updates.add(new Object[]{converted.get(), key});
                }
            }
        }
        try (PreparedStatement update = connection.prepareStatement(
                "UPDATE " + table + " SET " + column + " = ? WHERE " + id + " = ?")) {
            for (Object[] row : updates) {
                update.setString(1, (String) row[0]);
                update.setObject(2, row[1]);
                update.addBatch();
            }
            if (!updates.isEmpty()) update.executeBatch();
        }
        log.info("Template language: {}.{}: {} converted, {} left as they were", table, column, updates.size(),
                unconverted);
    }

    private static Optional<String> title(String text) {
        return LegacyTemplates.convertTitle(text).filter(converted -> converted.length() <= TITLE_MAX);
    }

    /** Every string of the payload converted; the row as it was when any string can't be (or it doesn't parse). */
    private static Optional<String> twitchat(String json, String event, Object id) {
        LegacyTemplates.JsonConversion conversion = LegacyTemplates.convertJson(json, LegacyTemplates.twitchatNames(event));
        if (conversion.json().length() > TWITCHAT_DATA_MAX) return Optional.empty();
        if (conversion.unconvertible() > 0) {
            // the rest of it converted: only the strings that can't be stay as they were
            log.warn("Template language: {} string(s) of twitchat_event_action.data_json of id {} ({}) left as "
                    + "they were (their render couldn't be kept)", conversion.unconvertible(), id, event);
        }
        return Optional.of(conversion.json());
    }

    private static Optional<String> discord(String content, String events, Object id) {
        return LegacyTemplates.convertDiscord(content, discordScope(events))
                .filter(converted -> converted.length() <= DISCORD_MAX);
    }

    /** What a Discord message of a webhook subscribed to {@code events} reads: those events', and every game event's. */
    private static TemplateScope discordScope(String events) {
        List<TemplateScope> scopes = new ArrayList<>();
        if (ALL_EVENTS.equals(events)) {
            scopes.addAll(TemplateCatalog.allEvents());
        } else if (events != null && !events.isBlank()) {
            for (String wire : events.split(",")) {
                tryScope(wire.trim(), TemplateCatalog::event).ifPresent(scopes::add);
            }
        }
        for (OutboundEventType type : OutboundEventType.values()) {
            if (type.gameEvent()) scopes.add(TemplateCatalog.event(type.wireName()));
        }
        return TemplateScope.union(scopes.toArray(TemplateScope[]::new));
    }

    private static Optional<TemplateScope> tryScope(String wire, Function<String, TemplateScope> scope) {
        try {
            return Optional.of(scope.apply(wire));
        } catch (IllegalArgumentException e) {
            // a name saved before a rename subscribes to nothing
            return Optional.empty();
        }
    }
}
