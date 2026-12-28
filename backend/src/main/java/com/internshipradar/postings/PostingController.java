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
 * GET /api/postings?page=0&size=50: newest postings first.
 * Filters, scores and the internship-only default arrive in later slices.
 * Out-of-range page or size values are rejected with HTTP 400 by Spring's built-in parameter validation.
 */
@RestController
public class PostingController {

    public record PostingSummary(long id, String company, String title, String location, String url,
                                 String source, Instant postedAt, Instant firstSeenAt) {
    }

    public record Page(List<PostingSummary> items, int page, int size, long total) {
    }

    private final JdbcClient jdbc;

    public PostingController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/postings")
    public Page list(@RequestParam(defaultValue = "0") @Min(0) int page,
                     @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        List<PostingSummary> items = jdbc.sql("""
                SELECT p.id, c.name AS company, p.title, p.location, p.url, s.name AS source,
                       p.posted_at, p.first_seen_at
                FROM postings p
                JOIN companies c ON c.id = p.company_id
                JOIN sources s ON s.id = p.source_id
                ORDER BY COALESCE(p.posted_at, p.first_seen_at) DESC, p.id DESC
                LIMIT :limit OFFSET :offset
                """)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query((rs, n) -> new PostingSummary(
                        rs.getLong("id"),
                        rs.getString("company"),
                        rs.getString("title"),
                        rs.getString("location"),
                        rs.getString("url"),
                        rs.getString("source"),
                        Db.instant(rs, "posted_at"),
                        Db.instant(rs, "first_seen_at")))
                .list();
        long total = jdbc.sql("SELECT count(*) FROM postings").query(Long.class).single();
        return new Page(items, page, size, total);
    }
}
