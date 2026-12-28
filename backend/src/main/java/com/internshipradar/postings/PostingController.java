package com.internshipradar.postings;

import java.time.Instant;
import java.util.List;

import com.internshipradar.ingest.Db;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/postings?page=0&size=50&internshipsOnly=true: open postings, newest first.
 *
 * Reads from the visible_postings view, which already hides closed postings (R4) and shows a job
 * listed on several sources only once (R3). Internships only by default (R5).
 * Out-of-range page or size values are rejected with HTTP 400 by Spring's built-in parameter validation.
 */
@RestController
public class PostingController {

    public record PostingSummary(long id, String company, String title, String location, String url,
                                 String source, boolean internship, Instant postedAt, Instant firstSeenAt) {
    }

    public record Page(List<PostingSummary> items, int page, int size, long total) {
    }

    private final JdbcClient jdbc;

    public PostingController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/postings")
    public Page list(@RequestParam(defaultValue = "0") @Min(0) int page,
                     @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size,
                     @RequestParam(defaultValue = "true") boolean internshipsOnly) {
        List<PostingSummary> items = jdbc.sql("""
                SELECT p.id, c.name AS company, p.title, p.location, p.url, s.name AS source,
                       p.is_internship, p.posted_at, p.first_seen_at
                FROM visible_postings p
                JOIN companies c ON c.id = p.company_id
                JOIN sources s ON s.id = p.source_id
                WHERE p.is_internship OR NOT :internshipsOnly
                ORDER BY COALESCE(p.posted_at, p.first_seen_at) DESC, p.id DESC
                LIMIT :limit OFFSET :offset
                """)
                .param("internshipsOnly", internshipsOnly)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query((rs, n) -> new PostingSummary(
                        rs.getLong("id"),
                        rs.getString("company"),
                        rs.getString("title"),
                        rs.getString("location"),
                        rs.getString("url"),
                        rs.getString("source"),
                        rs.getBoolean("is_internship"),
                        Db.instant(rs, "posted_at"),
                        Db.instant(rs, "first_seen_at")))
                .list();
        long total = jdbc.sql("SELECT count(*) FROM visible_postings p WHERE p.is_internship OR NOT :internshipsOnly")
                .param("internshipsOnly", internshipsOnly)
                .query(Long.class)
                .single();
        return new Page(items, page, size, total);
    }
}
