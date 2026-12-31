package com.internshipradar.applications;

import static com.internshipradar.ingest.Db.ts;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.internshipradar.ingest.Db;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** Every query includes user_id, so a user can only ever see or change their own applications (R7). */
@Repository
public class ApplicationStore {

    private static final String SELECT = """
            SELECT a.*, p.title, c.name AS company, p.location, p.url, p.closed_at IS NOT NULL AS posting_closed
            FROM applications a
            JOIN postings p ON p.id = a.posting_id
            JOIN companies c ON c.id = p.company_id
            """;

    private final JdbcClient jdbc;

    public ApplicationStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Follow-ups that are due soonest first, then the most recently changed. */
    public List<Application> list(long userId) {
        return jdbc.sql(SELECT + " WHERE a.user_id = :user ORDER BY a.follow_up_on NULLS LAST, a.updated_at DESC, a.id DESC")
                .param("user", userId)
                .query((rs, n) -> map(rs))
                .list();
    }

    public Optional<Application> find(long userId, long id) {
        return jdbc.sql(SELECT + " WHERE a.user_id = :user AND a.id = :id")
                .param("user", userId).param("id", id)
                .query((rs, n) -> map(rs))
                .optional();
    }

    /** Lock the row while it's being changed, so two quick edits can't overwrite each other. */
    public Optional<Application> findForUpdate(long userId, long id) {
        return jdbc.sql(SELECT + " WHERE a.user_id = :user AND a.id = :id FOR UPDATE OF a")
                .param("user", userId).param("id", id)
                .query((rs, n) -> map(rs))
                .optional();
    }

    public boolean postingExists(long postingId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM postings WHERE id = :id)").param("id", postingId)
                .query(Boolean.class).single();
    }

    /** Returns the new id, or empty if this user already tracks this posting. */
    public Optional<Long> create(long userId, long postingId, String status, LocalDate appliedOn, LocalDate followUpOn,
                                 String notes, Instant respondedAt, Instant now) {
        try {
            return Optional.of(jdbc.sql("""
                    INSERT INTO applications (user_id, posting_id, status, applied_on, follow_up_on, notes,
                                              responded_at, created_at, updated_at)
                    VALUES (:user, :posting, :status, :appliedOn, :followUpOn, :notes, :respondedAt, :now, :now)
                    RETURNING id
                    """)
                    .param("user", userId).param("posting", postingId).param("status", status)
                    .param("appliedOn", appliedOn).param("followUpOn", followUpOn).param("notes", notes)
                    .param("respondedAt", ts(respondedAt)).param("now", ts(now))
                    .query(Long.class)
                    .single());
        } catch (DuplicateKeyException e) {
            return Optional.empty();
        }
    }

    public void update(long userId, long id, String status, LocalDate appliedOn, LocalDate followUpOn, String notes,
                       Instant respondedAt, Instant now) {
        jdbc.sql("""
                UPDATE applications SET status = :status, applied_on = :appliedOn, follow_up_on = :followUpOn,
                       notes = :notes, responded_at = :respondedAt, updated_at = :now
                WHERE user_id = :user AND id = :id
                """)
                .param("user", userId).param("id", id).param("status", status)
                .param("appliedOn", appliedOn).param("followUpOn", followUpOn).param("notes", notes)
                .param("respondedAt", ts(respondedAt)).param("now", ts(now))
                .update();
    }

    /** Stop tracking an application. Returns false if the user has no such application. */
    public boolean delete(long userId, long id) {
        return jdbc.sql("DELETE FROM applications WHERE user_id = :user AND id = :id")
                .param("user", userId).param("id", id).update() == 1;
    }

    private static Application map(ResultSet rs) throws SQLException {
        return new Application(
                rs.getLong("id"),
                rs.getLong("posting_id"),
                rs.getString("title"),
                rs.getString("company"),
                rs.getString("location"),
                rs.getString("url"),
                rs.getBoolean("posting_closed"),
                rs.getString("status"),
                rs.getObject("applied_on", LocalDate.class),
                rs.getObject("follow_up_on", LocalDate.class),
                rs.getString("notes"),
                Db.instant(rs, "responded_at"),
                Db.instant(rs, "created_at"),
                Db.instant(rs, "updated_at"));
    }
}
