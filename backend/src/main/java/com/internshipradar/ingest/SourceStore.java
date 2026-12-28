package com.internshipradar.ingest;

import static com.internshipradar.ingest.Db.ts;

import java.time.Instant;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads and writes the sources table: one row per source, with its on/off switch and backoff state. */
@Repository
public class SourceStore {

    public record SourceState(String id, boolean enabled, int consecutiveFailures, Instant nextAttemptAt) {
    }

    private final JdbcClient jdbc;

    public SourceStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Make sure the source has a row, and copy its current name and on/off switch from config. */
    public void register(String id, String name, boolean enabled) {
        jdbc.sql("""
                INSERT INTO sources (id, name, enabled) VALUES (:id, :name, :enabled)
                ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name, enabled = EXCLUDED.enabled
                """)
                .param("id", id).param("name", name).param("enabled", enabled)
                .update();
    }

    public Optional<SourceState> find(String id) {
        return jdbc.sql("SELECT id, enabled, consecutive_failures, next_attempt_at FROM sources WHERE id = :id")
                .param("id", id)
                .query((rs, n) -> new SourceState(
                        rs.getString("id"),
                        rs.getBoolean("enabled"),
                        rs.getInt("consecutive_failures"),
                        Db.instant(rs, "next_attempt_at")))
                .optional();
    }

    public void recordSuccess(String id, Instant at) {
        jdbc.sql("""
                UPDATE sources SET last_success_at = :at, consecutive_failures = 0, next_attempt_at = NULL
                WHERE id = :id
                """)
                .param("id", id).param("at", ts(at))
                .update();
    }

    public void recordFailure(String id, int consecutiveFailures, Instant nextAttemptAt) {
        jdbc.sql("""
                UPDATE sources SET consecutive_failures = :failures, next_attempt_at = :next
                WHERE id = :id
                """)
                .param("id", id).param("failures", consecutiveFailures).param("next", ts(nextAttemptAt))
                .update();
    }
}
