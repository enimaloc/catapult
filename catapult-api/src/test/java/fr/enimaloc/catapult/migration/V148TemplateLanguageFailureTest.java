package fr.enimaloc.catapult.migration;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import db.migration.V148__template_language;
import org.flywaydb.core.api.migration.Context;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** A text whose conversion throws is left as it was, logged with the failure's kind and never its content. */
class V148TemplateLanguageFailureTest {

    private static final String MEMBER_TEXT = "{\"message\":\"secret {{gameName}}\"}";

    private final Logger logger = (Logger) LoggerFactory.getLogger(V148__template_language.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();

    @BeforeEach
    void attach() {
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void detach() {
        logger.detachAppender(logs);
    }

    @Test
    void aConversionThatThrows_isLoggedByItsKind_withoutTheText() throws Exception {
        Connection connection = mock(Connection.class);
        PreparedStatement empty = mock(PreparedStatement.class);
        ResultSet none = mock(ResultSet.class);
        when(empty.executeQuery()).thenReturn(none);
        when(connection.prepareStatement(anyString())).thenReturn(empty);
        PreparedStatement twitchat = mock(PreparedStatement.class);
        ResultSet row = mock(ResultSet.class);
        when(row.next()).thenReturn(true, false);
        when(row.getObject(1)).thenReturn("row-1");
        when(row.getString(2)).thenReturn(MEMBER_TEXT);
        // no event type: the names of the event can't be looked up
        when(row.getString(3)).thenReturn(null);
        when(twitchat.executeQuery()).thenReturn(row);
        when(connection.prepareStatement(contains("FROM twitchat_event_action"))).thenReturn(twitchat);
        Context context = mock(Context.class);
        when(context.getConnection()).thenReturn(connection);

        new V148__template_language().migrate(context);

        assertThat(logs.list).anySatisfy(event -> assertThat(event.getFormattedMessage())
                .contains("twitchat_event_action.data_json", "row-1", "NullPointerException"));
        assertThat(logs.list).noneSatisfy(event -> assertThat(event.getFormattedMessage()).contains("secret"));
        verify(empty, never()).executeBatch();
    }
}
