package com.pulsewatch;

import org.springframework.jdbc.core.JdbcTemplate;

public final class TestDatabase {

    private TestDatabase() {
    }

    /** Deletes children before parents, as the foreign keys require. */
    public static void clear(JdbcTemplate jdbc) {
        for (String table : new String[] {"notifications", "incidents", "check_results", "monitors"}) {
            jdbc.update("DELETE FROM " + table);
        }
    }
}
