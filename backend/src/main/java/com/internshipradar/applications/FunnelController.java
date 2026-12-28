package com.internshipradar.applications;

import java.util.LinkedHashMap;
import java.util.Map;

import com.internshipradar.auth.CurrentUser;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/stats/funnel (R13): how many applications are in each status, and what share of the ones
 * you sent got a response.
 *
 *   submitted    = every application past "saved"
 *   responded    = those that ever reached interviewing, offer or rejected
 *   responseRate = responded / submitted, or null when nothing has been submitted yet
 */
@RestController
public class FunnelController {

    public record Funnel(Map<String, Long> counts, long total, long submitted, long responded, Double responseRate) {
    }

    private final JdbcClient jdbc;

    public FunnelController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/stats/funnel")
    public Funnel funnel(@AuthenticationPrincipal CurrentUser user) {
        Map<String, Long> counts = new LinkedHashMap<>();
        ApplicationRules.STATUSES.forEach(s -> counts.put(s, 0L)); // every status appears, in funnel order
        jdbc.sql("SELECT status, count(*) AS n FROM applications WHERE user_id = :user GROUP BY status")
                .param("user", user.id())
                .query(rs -> {
                    counts.put(rs.getString("status"), rs.getLong("n"));
                });

        long[] totals = jdbc.sql("""
                SELECT count(*) AS total,
                       count(*) FILTER (WHERE status <> 'saved') AS submitted,
                       count(*) FILTER (WHERE responded_at IS NOT NULL) AS responded
                FROM applications WHERE user_id = :user
                """)
                .param("user", user.id())
                .query((rs, n) -> new long[] {rs.getLong("total"), rs.getLong("submitted"), rs.getLong("responded")})
                .single();

        Double rate = totals[1] == 0 ? null : (double) totals[2] / totals[1];
        return new Funnel(counts, totals[0], totals[1], totals[2], rate);
    }
}
