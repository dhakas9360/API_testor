package com.pulsewatch.login;

import static org.assertj.core.api.Assertions.assertThat;

import com.pulsewatch.TestDatabase;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

/** Upgrades a database that was already in use before accounts existed. */
class AccountMigrationTest {

    @Test
    void monitorsSavedBeforeAccountsExistedBelongToTheOperator() {
        DriverManagerDataSource database = new DriverManagerDataSource(
                "jdbc:h2:mem:upgrade;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1", "sa", "");
        JdbcTemplate jdbc = new JdbcTemplate(database);
        Flyway.configure().dataSource(database).target("5").load().migrate();
        jdbc.update("""
                INSERT INTO monitors (name, url, http_method, expected_status, interval_seconds, timeout_ms,
                                      enabled, next_check_at, created_at, updated_at)
                VALUES ('Old API', 'https://example.com', 'GET', 200, 60, 5000, TRUE,
                        '2026-01-01', '2026-01-01', '2026-01-01')""");

        Flyway.configure().dataSource(database).load().migrate();

        assertThat(jdbc.queryForObject("SELECT owner_id FROM monitors WHERE name = 'Old API'", Long.class))
                .isEqualTo(TestDatabase.operatorId(jdbc));
    }
}
