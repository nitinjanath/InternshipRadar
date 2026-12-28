package com.internshipradar.profile;

import static com.internshipradar.ingest.Db.ts;

import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Reads and writes profiles. Every query is keyed by user id, so one user never sees another's profile (R7). */
@Repository
public class ProfileStore {

    private final JdbcClient jdbc;

    public ProfileStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Profile> find(long userId) {
        return jdbc.sql("SELECT * FROM profiles WHERE user_id = :user")
                .param("user", userId)
                .query((rs, n) -> map(rs))
                .optional();
    }

    /** Every user who has saved a profile, with that profile (used to re-score everyone after a fetch). */
    public Map<Long, Profile> findAll() {
        var result = new java.util.LinkedHashMap<Long, Profile>();
        jdbc.sql("SELECT * FROM profiles ORDER BY user_id")
                .query((ResultSet rs) -> {
                    result.put(rs.getLong("user_id"), map(rs));
                });
        return result;
    }

    public void save(long userId, Profile p, Instant now) {
        jdbc.sql("""
                INSERT INTO profiles (user_id, resume_text, skills, locations, grad_year, degree,
                                      include_keywords, exclude_keywords, alert_threshold, daily_alert_cap, updated_at)
                VALUES (:user, :resume, :skills, :locations, :gradYear, :degree,
                        :include, :exclude, :threshold, :cap, :now)
                ON CONFLICT (user_id) DO UPDATE SET
                    resume_text = EXCLUDED.resume_text, skills = EXCLUDED.skills, locations = EXCLUDED.locations,
                    grad_year = EXCLUDED.grad_year, degree = EXCLUDED.degree,
                    include_keywords = EXCLUDED.include_keywords, exclude_keywords = EXCLUDED.exclude_keywords,
                    alert_threshold = EXCLUDED.alert_threshold, daily_alert_cap = EXCLUDED.daily_alert_cap,
                    updated_at = EXCLUDED.updated_at
                """)
                .param("user", userId)
                .param("resume", p.resumeText())
                .param("skills", p.skills().toArray(String[]::new))
                .param("locations", p.locations().toArray(String[]::new))
                .param("gradYear", p.gradYear())
                .param("degree", p.degree())
                .param("include", p.includeKeywords().toArray(String[]::new))
                .param("exclude", p.excludeKeywords().toArray(String[]::new))
                .param("threshold", p.alertThreshold())
                .param("cap", p.dailyAlertCap())
                .param("now", ts(now))
                .update();
    }

    private static Profile map(ResultSet rs) throws SQLException {
        return new Profile(
                rs.getString("resume_text"),
                list(rs.getArray("skills")),
                list(rs.getArray("locations")),
                rs.getObject("grad_year", Integer.class),   // may be null
                rs.getString("degree"),
                list(rs.getArray("include_keywords")),
                list(rs.getArray("exclude_keywords")),
                rs.getInt("alert_threshold"),
                rs.getInt("daily_alert_cap"));
    }

    private static List<String> list(Array array) throws SQLException {
        return array == null ? List.of() : List.of((String[]) array.getArray());
    }
}
