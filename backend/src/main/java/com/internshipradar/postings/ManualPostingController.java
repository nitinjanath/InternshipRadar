package com.internshipradar.postings;

import java.time.Clock;
import java.time.Instant;

import com.internshipradar.ingest.PostingStore;
import com.internshipradar.ingest.RawPosting;
import com.internshipradar.ingest.SourceStore;
import com.internshipradar.scoring.MatchService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * POST /api/postings: the third source, "manual add". The user pastes a posting's URL and details,
 * which works for any company, even one with no public job feed. This is the fallback that always works.
 *
 * The posting's URL is its external id, so adding the same URL twice updates the posting instead of
 * duplicating it (R2). Like every posting, it is shared: all users see it, scored against their own profile.
 */
@RestController
public class ManualPostingController {

    public static final String SOURCE_ID = "manual";
    public static final String SOURCE_NAME = "Added by hand";

    public record NewPosting(
            @NotBlank @Size(max = 200) String company,
            @NotBlank @Size(max = 300) String title,
            @Size(max = 200) String location,
            @NotBlank @Size(max = 2000) @Pattern(regexp = "https?://\\S+") String url,
            @Size(max = 50_000) String description) {
    }

    /** visible is false when the posting duplicates one already listed (R3), which is then shown instead. */
    public record Added(long id, boolean visible) {
    }

    private final SourceStore sources;
    private final PostingStore postings;
    private final MatchService matches;
    private final JdbcClient jdbc;
    private final Clock clock;

    public ManualPostingController(SourceStore sources, PostingStore postings, MatchService matches,
                                   JdbcClient jdbc, Clock clock) {
        this.sources = sources;
        this.postings = postings;
        this.matches = matches;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @PostMapping("/api/postings")
    @ResponseStatus(HttpStatus.CREATED)
    public Added add(@Valid @RequestBody NewPosting body) {
        Instant now = clock.instant();
        sources.register(SOURCE_ID, SOURCE_NAME, true);
        String url = body.url().strip();
        RawPosting raw = new RawPosting(url, body.company().strip(), body.title().strip(),
                blankToNull(body.location()), body.description() == null ? "" : body.description().strip(), url, null);
        long id = postings.saveManual(SOURCE_ID, raw, now);
        sources.recordSuccess(SOURCE_ID, now);
        matches.rescorePosting(id);
        boolean visible = jdbc.sql("SELECT count(*) FROM visible_postings WHERE id = :id").param("id", id)
                .query(Integer.class).single() == 1;
        return new Added(id, visible);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
