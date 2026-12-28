package com.internshipradar.ingest;

import static com.internshipradar.ingest.Db.ts;

import java.time.Instant;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** One fetch_log row per fetch attempt: started as "running", then finished as "success" or "failed". */
@Repository
public class FetchLogStore {

    private static final int MAX_ERROR_CHARS = 2_000;
    private static final int MAX_RAW_CHARS = 200_000;

    private final JdbcClient jdbc;

    public FetchLogStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public long start(String sourceId, Instant at) {
        return jdbc.sql("""
                INSERT INTO fetch_log (source_id, started_at, status) VALUES (:source, :at, 'running')
                RETURNING id
                """)
                .param("source", sourceId).param("at", ts(at))
                .query(Long.class)
                .single();
    }

    public void succeed(long id, Instant at, IngestCounts counts) {
        jdbc.sql("""
                UPDATE fetch_log
                SET finished_at = :at, status = 'success', fetched = :fetched, inserted = :inserted, updated = :updated
                WHERE id = :id
                """)
                .param("id", id).param("at", ts(at))
                .param("fetched", counts.fetched()).param("inserted", counts.inserted()).param("updated", counts.updated())
                .update();
    }

    public void fail(long id, Instant at, String error, String rawResponse) {
        jdbc.sql("""
                UPDATE fetch_log
                SET finished_at = :at, status = 'failed', error = :error, raw_response = :raw
                WHERE id = :id
                """)
                .param("id", id).param("at", ts(at))
                .param("error", Text.truncate(error, MAX_ERROR_CHARS))
                .param("raw", Text.truncate(rawResponse, MAX_RAW_CHARS))
                .update();
    }
}
