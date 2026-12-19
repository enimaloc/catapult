package fr.enimaloc.catapult.migration;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/** V148 is Java: found where FlywayConfig looks, among the SQL migrations, without a Postgres to run it on. */
class V148TemplateLanguageDiscoveryTest {

    @Test
    void isDiscoveredWithTheSqlMigrations() {
        DriverManagerDataSource h2 = new DriverManagerDataSource("jdbc:h2:mem:v148;DB_CLOSE_DELAY=-1", "sa", "");
        MigrationInfo[] all = Flyway.configure().dataSource(h2).locations("classpath:db/migration").load()
                .info().all();
        assertThat(Arrays.stream(all).filter(m -> m.getVersion() != null && m.getVersion().getVersion().equals("148")))
                .singleElement().satisfies(m -> {
                    assertThat(m.getScript()).contains("V148__template_language");
                    assertThat(m.getType().name()).isEqualTo("JDBC");
                });
    }
}
