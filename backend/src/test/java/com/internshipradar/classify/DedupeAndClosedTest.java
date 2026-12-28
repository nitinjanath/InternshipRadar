package com.internshipradar.classify;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.TestClockConfig.MutableClock;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.ingest.RawPosting;
import com.internshipradar.postings.PostingController;
import com.internshipradar.profile.Profile;
import com.internshipradar.scoring.MatchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Acceptance checks for R3 (same job on two sources shows once), R4 (closed detection) and R5 (default filter). */
@IntegrationTest
class DedupeAndClosedTest {

    @Autowired IngestService ingest;
    @Autowired PostingRecomputer recomputer;
    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired MutableClock clock;
    @Autowired MatchService matches;

    TestApi api;
    TestApi.Session me;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        clock.set(Instant.parse("2027-01-15T12:00:00Z"));
        api = new TestApi(http);
        me = api.register("me@example.com");
        api.saveProfile(me, Profile.empty());
    }

    // ---- R3 ----

    @Test
    void theSameJobOnTwoSourcesIsShownOnce() {
        ingest.run(new FakeSource("fake:greenhouse", List.of(
                posting("gh-1", "Acme, Inc.", "Software Engineering Intern (Summer 2027)", "San Francisco, CA"))), true);
        clock.advance(Duration.ofMinutes(1));
        ingest.run(new FakeSource("fake:github-list", List.of(
                posting("row-7", "ACME", "Software Engineering Intern - Summer 2027", "San Francisco, California"))), true);

        assertThat(jdbc.sql("SELECT count(*) FROM postings").query(Long.class).single()).isEqualTo(2);
        PostingController.Page page = list("");
        assertThat(page.total()).isEqualTo(1);
        assertThat(page.items().get(0).sourceId()).isEqualTo("fake:greenhouse"); // the listing seen first
    }

    @Test
    void twoSameKeyPostingsOnOneSourceAreBothShown() {
        // Same company, title and city on one board is usually two teams, not a duplicate.
        ingest.run(new FakeSource("fake:a", List.of(
                posting("1", "Acme", "Software Engineer Intern", "Menlo Park, CA"),
                posting("2", "Acme", "Software Engineer Intern", "Menlo Park, CA"))), true);
        clock.advance(Duration.ofMinutes(1));
        ingest.run(new FakeSource("fake:b", List.of(
                posting("x", "Acme", "Software Engineer Intern", "Menlo Park, CA"))), true);

        PostingController.Page page = list("");
        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).allMatch(p -> p.sourceId().equals("fake:a"));
    }

    @Test
    void ifThePrimaryListingClosesTheOtherSourceTakesOver() {
        FakeSource a = new FakeSource("fake:a", List.of(posting("1", "Acme", "Data Intern", "Austin, TX")));
        FakeSource b = new FakeSource("fake:b", List.of(posting("9", "Acme", "Data Intern", "Austin, TX")));
        ingest.run(a, true);
        clock.advance(Duration.ofMinutes(1));
        ingest.run(b, true);
        assertThat(list("").items()).extracting(PostingController.PostingSummary::sourceId).containsExactly("fake:a");

        a.setPostings(List.of());
        for (int i = 0; i < 3; i++) {
            runAgain(a);
        }

        assertThat(list("").items()).extracting(PostingController.PostingSummary::sourceId).containsExactly("fake:b");
    }

    @Test
    void theSameTitleInDifferentCitiesIsShownTwice() {
        ingest.run(new FakeSource("fake:a", List.of(
                posting("1", "Acme", "SWE Intern", "San Francisco, CA"),
                posting("2", "Acme", "SWE Intern", "New York, NY"))), true);

        assertThat(list("").total()).isEqualTo(2);
    }

    // ---- R4 ----

    @Test
    void aPostingMissingFromThreeFetchesIsClosedAndReopensWhenItReturns() {
        RawPosting stays = posting("1", "Acme", "Intern A");
        RawPosting goes = posting("2", "Acme", "Intern B");
        FakeSource source = new FakeSource("fake:a", List.of(stays, goes));
        ingest.run(source, true);

        source.setPostings(List.of(stays));
        runAgain(source);                    // miss 1
        runAgain(source);                    // miss 2
        assertThat(closedAt("2")).isNull();
        assertThat(list("").total()).isEqualTo(2);

        runAgain(source);                    // miss 3 → closed
        assertThat(closedAt("2")).isEqualTo(clock.instant());
        assertThat(closedAt("1")).isNull();
        assertThat(list("").total()).isEqualTo(1);

        source.setPostings(List.of(stays, goes));
        runAgain(source);                    // it's back → reopened, misses reset
        assertThat(closedAt("2")).isNull();
        assertThat(missedFetches("2")).isZero();
        assertThat(list("").total()).isEqualTo(2);
    }

    @Test
    void aFailedFetchDoesNotCountAsAMiss() {
        FakeSource source = new FakeSource("fake:a", List.of(posting("1", "Acme", "Intern A")));
        ingest.run(source, true);

        source.failWith("HTTP 503");
        for (int i = 0; i < 5; i++) {
            clock.advance(Duration.ofHours(13)); // longer than the maximum backoff, so each run really tries
            assertThat(ingest.run(source, true)).isEqualTo(IngestService.Outcome.FAILED);
        }

        assertThat(missedFetches("1")).isZero();
        assertThat(closedAt("1")).isNull();
    }

    @Test
    void missesAreCountedPerSource() {
        FakeSource a = new FakeSource("fake:a", List.of(posting("1", "Acme", "Intern A")));
        FakeSource b = new FakeSource("fake:b", List.of(posting("1", "Globex", "Intern B")));
        ingest.run(a, true);
        ingest.run(b, true);

        b.setPostings(List.of());
        for (int i = 0; i < 3; i++) {
            runAgain(a);
            runAgain(b);
        }

        assertThat(jdbc.sql("SELECT closed_at IS NULL FROM postings WHERE source_id = 'fake:a'")
                .query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("SELECT closed_at IS NOT NULL FROM postings WHERE source_id = 'fake:b'")
                .query(Boolean.class).single()).isTrue();
    }

    // ---- R5 ----

    @Test
    void onlyInternshipsAreShownByDefault() {
        ingest.run(new FakeSource("fake:a", List.of(
                posting("1", "Acme", "Software Engineering Intern"),
                posting("2", "Acme", "Internal Tools Engineer"))), true);

        PostingController.Page byDefault = list("");
        assertThat(byDefault.total()).isEqualTo(1);
        assertThat(byDefault.items().get(0).title()).isEqualTo("Software Engineering Intern");

        assertThat(list("&internshipsOnly=false").total()).isEqualTo(2);
    }

    @Test
    void recomputeFixesPostingsStoredWithOutdatedRules() {
        ingest.run(new FakeSource("fake:a", List.of(posting("1", "Acme", "Software Engineering Intern"))), true);
        // Pretend an older version of the rules got this one wrong.
        jdbc.sql("UPDATE postings SET is_internship = FALSE, dedupe_key = NULL").update();

        assertThat(recomputer.recomputeAll()).isEqualTo(1);
        assertThat(recomputer.recomputeAll()).isZero(); // nothing left to change

        assertThat(jdbc.sql("SELECT is_internship FROM postings").query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("SELECT dedupe_key FROM postings").query(String.class).single())
                .isEqualTo("acme|software engineering intern|new york");
    }

    private void runAgain(FakeSource source) {
        clock.advance(Duration.ofMinutes(30));
        assertThat(ingest.run(source, true)).isEqualTo(IngestService.Outcome.SUCCESS);
    }

    private PostingController.Page list(String extraQuery) {
        matches.rescoreAll();
        return api.get(me, "/api/postings?size=50" + extraQuery, PostingController.Page.class).getBody();
    }

    private Instant closedAt(String externalId) {
        return jdbc.sql("SELECT closed_at FROM postings WHERE external_id = :id").param("id", externalId)
                .query((rs, n) -> com.internshipradar.ingest.Db.instant(rs, "closed_at"))
                .list().get(0); // not single(): it rejects a null value, and open postings have closed_at = null
    }

    private int missedFetches(String externalId) {
        return jdbc.sql("SELECT missed_fetches FROM postings WHERE external_id = :id").param("id", externalId)
                .query(Integer.class).single();
    }
}
