package com.internshipradar.health;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import com.internshipradar.config.RadarProperties;
import com.internshipradar.ingest.Db;
import com.internshipradar.postings.ManualPostingController;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/health: is the app up, can it reach the database, and how fresh is each source.
 * A source is "stale" when it is enabled but hasn't succeeded within radar.stale-after (R17).
 * For the manual source, last_success_at is simply when a posting was last added by hand.
 */
@RestController
public class HealthController {

    private final JdbcClient jdbc;
    private final Clock clock;
    private final RadarProperties props;

    public HealthController(JdbcClient jdbc, Clock clock, RadarProperties props) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.props = props;
    }

    @GetMapping("/api/health")
    public HealthResponse health() {
        Instant now = clock.instant();
        Instant staleBefore = now.minus(props.staleAfter());
        try {
            // For each source, also pull the error of its most recent fetch, if that fetch failed.
            List<SourceHealth> sources = jdbc.sql("""
                    SELECT s.id, s.name, s.enabled, s.last_success_at, s.consecutive_failures, s.next_attempt_at,
                           last_fetch.error AS last_error
                    FROM sources s
                    LEFT JOIN LATERAL (
                        SELECT f.status, f.error FROM fetch_log f
                        WHERE f.source_id = s.id ORDER BY f.started_at DESC, f.id DESC LIMIT 1
                    ) last_fetch ON last_fetch.status = 'failed'
                    ORDER BY s.name
                    """)
                    .query((rs, n) -> {
                        Instant lastSuccess = Db.instant(rs, "last_success_at");
                        boolean enabled = rs.getBoolean("enabled");
                        // The manual-add source never fetches, so it can't go stale.
                        boolean scheduled = !ManualPostingController.SOURCE_ID.equals(rs.getString("id"));
                        boolean stale = enabled && scheduled
                                && (lastSuccess == null || lastSuccess.isBefore(staleBefore));
                        return new SourceHealth(rs.getString("id"), rs.getString("name"), enabled, lastSuccess,
                                rs.getInt("consecutive_failures"), Db.instant(rs, "next_attempt_at"), stale,
                                rs.getString("last_error"));
                    })
                    .list();
            return new HealthResponse("ok", true, now, sources);
        } catch (RuntimeException e) {
            return new HealthResponse("degraded", false, now, List.of());
        }
    }

    public record HealthResponse(String status, boolean databaseUp, Instant checkedAt, List<SourceHealth> sources) {
    }

    public record SourceHealth(String id, String name, boolean enabled, Instant lastSuccessAt,
                               int consecutiveFailures, Instant nextAttemptAt, boolean stale, String lastError) {
    }
}
