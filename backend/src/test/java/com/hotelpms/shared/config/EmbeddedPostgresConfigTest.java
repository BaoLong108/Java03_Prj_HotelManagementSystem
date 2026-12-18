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
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(24);
            flyway.validate();
            assertThat(flyway.info().applied()).extracting(migration -> migration.getVersion().getVersion())
                    .containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12", "13", "14", "15", "16", "17", "18", "19", "20", "21", "22", "23", "24");
            try (var connection = datasource.getConnection(); var statement = connection.createStatement();
                 var rows = statement.executeQuery("""
                         SELECT regexp_replace(t.code, '^.._', ''), count(DISTINCT t.hotel_code),
                           count(DISTINCT t.base_price_per_night), count(DISTINCT md5(i.image_data))
                         FROM room_types t JOIN room_type_images i ON i.room_type_id=t.id AND i.is_cover
                         WHERE EXISTS (SELECT 1 FROM physical_rooms p WHERE p.room_type_id=t.id AND p.is_active)
                         GROUP BY 1
                         """)) {
                int types = 0;
                while (rows.next()) {
                    types++;
                    assertThat(rows.getInt(2)).isEqualTo(6);
                    assertThat(rows.getInt(3)).isEqualTo(6);
                    assertThat(rows.getInt(4)).isEqualTo(6);
                }
                assertThat(types).isEqualTo(5);
            }
        }
    }
}
