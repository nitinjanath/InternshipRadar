package com.internshipradar.labels;

import java.time.Clock;

import com.internshipradar.auth.CurrentUser;
import com.internshipradar.ingest.Db;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Good-fit / bad-fit labels (R16). They don't change the ranking; scripts/evaluate uses them to measure
 * how well each scorer ranks the postings you liked. Labels are private to the user who made them.
 */
@RestController
public class LabelController {

    public record LabelRequest(@NotNull @Pattern(regexp = "good|bad") String label) {
    }

    /** How many postings the user has labeled; the spec asks for at least 100 before comparing scorers. */
    public record Summary(int good, int bad) {
    }

    private final JdbcClient jdbc;
    private final Clock clock;

    public LabelController(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @PutMapping("/api/labels/{postingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void put(@AuthenticationPrincipal CurrentUser user, @PathVariable long postingId,
                    @Valid @RequestBody LabelRequest request) {
        boolean exists = jdbc.sql("SELECT EXISTS (SELECT 1 FROM postings WHERE id = :id)")
                .param("id", postingId).query(Boolean.class).single();
        if (!exists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such posting");
        }
        jdbc.sql("""
                INSERT INTO labels (user_id, posting_id, label, created_at) VALUES (:user, :posting, :label, :now)
                ON CONFLICT (user_id, posting_id) DO UPDATE SET label = EXCLUDED.label, created_at = EXCLUDED.created_at
                """)
                .param("user", user.id()).param("posting", postingId).param("label", request.label())
                .param("now", Db.ts(clock.instant()))
                .update();
    }

    @DeleteMapping("/api/labels/{postingId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal CurrentUser user, @PathVariable long postingId) {
        jdbc.sql("DELETE FROM labels WHERE user_id = :user AND posting_id = :posting")
                .param("user", user.id()).param("posting", postingId).update();
    }

    @GetMapping("/api/labels/summary")
    public Summary summary(@AuthenticationPrincipal CurrentUser user) {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE label = 'good') AS good, count(*) FILTER (WHERE label = 'bad') AS bad
                FROM labels WHERE user_id = :user
                """)
                .param("user", user.id())
                .query((rs, n) -> new Summary(rs.getInt("good"), rs.getInt("bad")))
                .single();
    }
}
