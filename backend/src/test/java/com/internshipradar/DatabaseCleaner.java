package com.internshipradar;

import org.springframework.jdbc.core.simple.JdbcClient;

/** Empties every data table so each test starts from a clean database. */
public final class DatabaseCleaner {

    private DatabaseCleaner() {
    }

    public static void clean(JdbcClient jdbc) {
        jdbc.sql("TRUNCATE users, fetch_log, postings, companies, sources RESTART IDENTITY CASCADE").update();
    }
}
