package com.pulsewatch;

import org.springframework.jdbc.core.JdbcTemplate;

public final class TestDatabase {

    private TestDatabase() {
    }

    /** Deletes children before parents, as the foreign keys require. Only the operator's account is left. */
    public static void clear(JdbcTemplate jdbc) {
        for (String table : new String[] {"notifications", "incidents", "check_results", "monitor_headers", "monitors"}) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("DELETE FROM accounts WHERE email <> 'operator'");
    }

    public static Long operatorId(JdbcTemplate jdbc) {
        return jdbc.queryForObject("SELECT id FROM accounts WHERE email = 'operator'", Long.class);
    }
}
