package com.internshipradar.postings;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internshipradar.auth.CurrentUser;
import com.internshipradar.config.RadarProperties;
import com.internshipradar.ingest.Db;
import com.internshipradar.profile.Profile;
import com.internshipradar.profile.ProfileStore;
import com.internshipradar.scoring.SkillGap;
import com.internshipradar.scoring.SkillVocabulary;
import com.internshipradar.web.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 *   GET    /api/postings/{id}          one posting with its description, your score and a skills gap
 *   PUT    /api/postings/{id}/hidden   "Not interested": hide it from your list
 *   DELETE /api/postings/{id}/hidden   show it again
 */
@RestController
public class PostingDetailController {

    public record Detail(long id, String title, String company, String location, String url, boolean internship,
                         boolean closed, Instant postedAt, Instant firstSeenAt, String description, Integer score,
                         List<String> reasons, String applicationStatus, Long applicationId, boolean hidden, SkillGap.Result skills) {
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcClient jdbc;
    private final ProfileStore profiles;
    private final String scorerVersion;
    private final Clock clock;

    public PostingDetailController(JdbcClient jdbc, ProfileStore profiles, RadarProperties props, Clock clock) {
        this.jdbc = jdbc;
        this.profiles = profiles;
        this.scorerVersion = props.scoring().activeVersion();
        this.clock = clock;
    }

    @GetMapping("/api/postings/{id}")
    public Detail get(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        Profile profile = profiles.find(user.id()).orElse(Profile.empty());
        List<String> skills = SkillVocabulary.effectiveSkills(profile.skills(), profile.resumeText());
        return jdbc.sql("""
                SELECT p.id, p.title, c.name AS company, p.location, p.url, p.is_internship, p.closed_at,
                       p.posted_at, p.first_seen_at, p.description_text, m.score, m.reasons::text AS reasons,
                       a.status AS application_status, a.id AS application_id, h.posting_id IS NOT NULL AS hidden
                FROM postings p
                JOIN companies c ON c.id = p.company_id
                LEFT JOIN matches m ON m.posting_id = p.id AND m.user_id = :user AND m.scorer_version = :version
                LEFT JOIN applications a ON a.posting_id = p.id AND a.user_id = :user
                LEFT JOIN hidden_postings h ON h.posting_id = p.id AND h.user_id = :user
                WHERE p.id = :id
                """)
                .param("id", id).param("user", user.id()).param("version", scorerVersion)
                .query((rs, n) -> {
                    String description = rs.getString("description_text");
                    String title = rs.getString("title");
                    return new Detail(rs.getLong("id"), title, rs.getString("company"), rs.getString("location"),
                            rs.getString("url"), rs.getBoolean("is_internship"), rs.getTimestamp("closed_at") != null,
                            Db.instant(rs, "posted_at"), Db.instant(rs, "first_seen_at"), description,
                            (Integer) rs.getObject("score"), reasons(rs.getString("reasons")),
                            rs.getString("application_status"), rs.getObject("application_id", Long.class), rs.getBoolean("hidden"),
                            SkillGap.compare(skills, title + "\n" + (description == null ? "" : description),
                                    rs.getString("company")));
                })
                .optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "No such posting"));
    }

    @PutMapping("/api/postings/{id}/hidden")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void hide(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        int inserted = jdbc.sql("""
                INSERT INTO hidden_postings (user_id, posting_id, created_at)
                SELECT :user, id, :now FROM postings WHERE id = :id
                ON CONFLICT DO NOTHING
                """)
                .param("user", user.id()).param("id", id).param("now", Db.ts(clock.instant()))
                .update();
        if (inserted == 0 && !exists(id)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "No such posting");
        }
    }

    @DeleteMapping("/api/postings/{id}/hidden")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unhide(@AuthenticationPrincipal CurrentUser user, @PathVariable long id) {
        jdbc.sql("DELETE FROM hidden_postings WHERE user_id = :user AND posting_id = :id")
                .param("user", user.id()).param("id", id).update();
    }

    private boolean exists(long id) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM postings WHERE id = :id)").param("id", id)
                .query(Boolean.class).single();
    }

    private static List<String> reasons(String json) {
        if (json == null) {
            return List.of();
        }
        try {
            return JSON.readValue(json, new TypeReference<List<String>>() { });
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
