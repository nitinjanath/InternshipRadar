package com.internshipradar.postings;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internshipradar.auth.CurrentUser;
import com.internshipradar.config.RadarProperties;
import com.internshipradar.ingest.Db;
import com.internshipradar.profile.ProfileStore;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /api/postings: the logged-in user's ranked list (R9, R11).
 *
 * Shows postings from the visible_postings view (open, each job once) that passed the user's hard
 * filters, with the active scorer's score and reasons. Optional filters: company, location, source,
 * minScore, newSince (only postings first seen after this time), internshipsOnly (default true),
 * postedWithinDays (only postings posted in the last n days; 0 = any time). A posting without a posted
 * date counts from when we first saw it.
 * Each posting also carries the user's application status for it, if they track it.
 * unlabeledOnly hides postings the user has labeled good or bad fit (R16).
 * Postings the user marked "Not interested" are left out; hiddenOnly=true lists only those, to bring one back.
 * Postings the user tracks in Applications (applied or saved) are left out too, since they live on that
 * tab; includeTracked=true keeps them (rating mode, so the rated sample isn't missing the ones you liked).
 * sort=score (default, best first), sort=newest, or sort=shuffled: a fixed random order for labeling, so
 * the labeled sample isn't picked by one scorer's ranking (which would make the comparison unfair).
 */
@RestController
public class PostingController {

    public record PostingSummary(long id, String company, String title, String location, String url,
                                 String sourceId, String source, boolean internship, Instant postedAt,
                                 Instant firstSeenAt, int score, List<String> reasons,
                                 String applicationStatus, String label) {
    }

    /** hasProfile is false until the user saves a profile; the UI then asks them to fill it in. */
    public record Page(List<PostingSummary> items, int page, int size, long total, boolean hasProfile) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    /** Shared by the list and the count queries so they always agree. */
    private static final String FROM_AND_WHERE = """
            FROM visible_postings p
            JOIN matches m ON m.posting_id = p.id AND m.user_id = :user AND m.scorer_version = :version
            JOIN companies c ON c.id = p.company_id
            JOIN sources s ON s.id = p.source_id
            LEFT JOIN applications a ON a.posting_id = p.id AND a.user_id = :user
            LEFT JOIN labels l ON l.posting_id = p.id AND l.user_id = :user
            LEFT JOIN hidden_postings h ON h.posting_id = p.id AND h.user_id = :user
            WHERE (p.is_internship OR NOT :internshipsOnly)
              AND m.score >= :minScore
              AND (:company = '' OR c.name ILIKE :companyLike ESCAPE '\\')
              AND (:location = '' OR p.location ILIKE :locationLike ESCAPE '\\')
              AND (:source = '' OR p.source_id = :source)
              AND (CAST(:newSince AS timestamptz) IS NULL OR p.first_seen_at > CAST(:newSince AS timestamptz))
              AND (CAST(:postedAfter AS timestamptz) IS NULL
                   OR COALESCE(p.posted_at, p.first_seen_at) > CAST(:postedAfter AS timestamptz))
              AND (NOT :unlabeledOnly OR l.label IS NULL)
              AND (h.posting_id IS NOT NULL) = :hiddenOnly
              AND (a.id IS NULL OR :includeTracked)
            """;

    private final JdbcClient jdbc;
    private final ProfileStore profiles;
    private final String scorerVersion;
    private final Clock clock;

    public PostingController(JdbcClient jdbc, ProfileStore profiles, RadarProperties props, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.profiles = profiles;
        this.scorerVersion = props.scoring().activeVersion();
    }

    @GetMapping("/api/postings")
    public Page list(@AuthenticationPrincipal CurrentUser user,
                     @RequestParam(defaultValue = "0") @Min(0) int page,
                     @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size,
                     @RequestParam(defaultValue = "true") boolean internshipsOnly,
                     @RequestParam(defaultValue = "0") @Min(0) @Max(100) int minScore,
                     @RequestParam(defaultValue = "") String company,
                     @RequestParam(defaultValue = "") String location,
                     @RequestParam(defaultValue = "") String source,
                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant newSince,
                     @RequestParam(defaultValue = "false") boolean unlabeledOnly,
                     @RequestParam(defaultValue = "false") boolean hiddenOnly,
                     @RequestParam(defaultValue = "0") @Min(0) @Max(365) int postedWithinDays,
                     @RequestParam(defaultValue = "false") boolean includeTracked,
                     @RequestParam(defaultValue = "score") @Pattern(regexp = "score|newest|shuffled") String sort) {
        // ORDER BY can't be a query parameter, so it's picked from fixed strings, never built from input.
        String orderBy = switch (sort) {
            case "newest" -> "COALESCE(p.posted_at, p.first_seen_at) DESC, p.id DESC";
            // Hashing the ids gives an order that looks random but stays the same between pages and visits.
            case "shuffled" -> "md5(p.id::text || ':' || :user), p.id";
            default -> "m.score DESC, COALESCE(p.posted_at, p.first_seen_at) DESC, p.id DESC";
        };

        List<PostingSummary> items = bind(jdbc.sql("""
                SELECT p.id, c.name AS company, p.title, p.location, p.url, p.source_id, s.name AS source,
                       p.is_internship, p.posted_at, p.first_seen_at, m.score, m.reasons::text AS reasons,
                       a.status AS application_status, l.label
                """ + FROM_AND_WHERE + " ORDER BY " + orderBy + " LIMIT :limit OFFSET :offset"),
                user, internshipsOnly, minScore, company, location, source, newSince, unlabeledOnly, hiddenOnly,
                postedWithinDays, includeTracked)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query((rs, n) -> new PostingSummary(
                        rs.getLong("id"),
                        rs.getString("company"),
                        rs.getString("title"),
                        rs.getString("location"),
                        rs.getString("url"),
                        rs.getString("source_id"),
                        rs.getString("source"),
                        rs.getBoolean("is_internship"),
                        Db.instant(rs, "posted_at"),
                        Db.instant(rs, "first_seen_at"),
                        rs.getInt("score"),
                        parseReasons(rs.getString("reasons")),
                        rs.getString("application_status"),
                        rs.getString("label")))
                .list();
        long total = bind(jdbc.sql("SELECT count(*) " + FROM_AND_WHERE),
                user, internshipsOnly, minScore, company, location, source, newSince, unlabeledOnly, hiddenOnly,
                postedWithinDays, includeTracked)
                .query(Long.class)
                .single();
        return new Page(items, page, size, total, profiles.find(user.id()).isPresent());
    }

    private JdbcClient.StatementSpec bind(JdbcClient.StatementSpec spec, CurrentUser user, boolean internshipsOnly,
                                          int minScore, String company, String location, String source,
                                          Instant newSince, boolean unlabeledOnly, boolean hiddenOnly,
                                          int postedWithinDays, boolean includeTracked) {
        return spec
                .param("includeTracked", includeTracked)
                .param("postedAfter", postedWithinDays == 0 ? null
                        : Db.ts(clock.instant().minus(Duration.ofDays(postedWithinDays))))
                .param("hiddenOnly", hiddenOnly)
                .param("unlabeledOnly", unlabeledOnly)
                .param("user", user.id())
                .param("version", scorerVersion)
                .param("internshipsOnly", internshipsOnly)
                .param("minScore", minScore)
                .param("company", company.strip())
                .param("companyLike", like(company))
                .param("location", location.strip())
                .param("locationLike", like(location))
                .param("source", source.strip())
                .param("newSince", Db.ts(newSince));
    }

    /**
     * How fresh the list is, for the line above the postings: when the sources were last read
     * successfully, and how many internships were posted in the last day and week.
     */
    public record Freshness(Instant lastCheckedAt, long postedLastDay, long postedLastWeek) {
    }

    @GetMapping("/api/postings/freshness")
    public Freshness freshness() {
        Instant lastChecked = jdbc.sql("SELECT max(last_success_at) AS t FROM sources")
                .query((rs, n) -> Db.instant(rs, "t")).single();
        Instant now = clock.instant();
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE COALESCE(posted_at, first_seen_at) > :dayAgo),
                       count(*) FILTER (WHERE COALESCE(posted_at, first_seen_at) > :weekAgo)
                FROM visible_postings WHERE is_internship
                """)
                .param("dayAgo", Db.ts(now.minus(Duration.ofDays(1))))
                .param("weekAgo", Db.ts(now.minus(Duration.ofDays(7))))
                .query((rs, n) -> new Freshness(lastChecked, rs.getLong(1), rs.getLong(2)))
                .single();
    }

    /** "%text%" for ILIKE, with %, _ and \ escaped so they're matched literally. */
    static String like(String text) {
        String escaped = text.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }

    private static List<String> parseReasons(String json) {
        try {
            return JSON.readValue(json, STRING_LIST);
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
