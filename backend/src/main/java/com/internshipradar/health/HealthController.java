package com.internshipradar.health;

import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/health: is the app up, can it reach the database, and how fresh is each source.
 *
 * In Slice 0 the sources table is empty, so "sources" is an empty list. Slice 1 fills it in,
 * and R17 (stale-source detection) builds on this same endpoint.
 */
@RestController
public class HealthController {

    private final JdbcClient jdbc;

    public HealthController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/health")
    public HealthResponse health() {
        boolean databaseUp;
        List<SourceHealth> sources = List.of();
        try {
            sources = jdbc.sql("""
                    SELECT name, enabled, last_success_at, consecutive_failures
                    FROM sources
                    ORDER BY name
                    """)
                    .query(SourceHealth.class)
                    .list();
            databaseUp = true;
        } catch (RuntimeException e) {
            databaseUp = false;
        }
        return new HealthResponse(databaseUp ? "ok" : "degraded", databaseUp, Instant.now(), sources);
    }

    public record HealthResponse(String status, boolean databaseUp, Instant checkedAt, List<SourceHealth> sources) {
    }

    public record SourceHealth(String name, boolean enabled, Instant lastSuccessAt, int consecutiveFailures) {
    }
}
