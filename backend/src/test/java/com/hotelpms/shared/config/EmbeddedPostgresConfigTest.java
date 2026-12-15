package com.hotelpms.shared.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

class EmbeddedPostgresConfigTest {
    @Test
    void embeddedDatasourceConnectsToTheNamedDatabaseAndAppliesTheSharedMigrations() throws Exception {
        var configuration = new EmbeddedPostgresConfig(0);
        try (var postgres = configuration.embeddedPostgres()) {
            var datasource = configuration.embeddedDataSource(postgres);
            try (var connection = datasource.getConnection(); var query = connection.createStatement();
                 var result = query.executeQuery("SELECT current_database()")) {
                assertThat(result.next()).isTrue();
                assertThat(result.getString(1)).isEqualTo("hotel_pms");
            }
            var flyway = Flyway.configure().dataSource(datasource).load();
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(14);
            flyway.validate();
            assertThat(flyway.info().applied()).extracting(migration -> migration.getVersion().getVersion())
                    .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14");
        }
    }
}
