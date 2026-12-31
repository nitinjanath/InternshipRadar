package com.internshipradar.postings;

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
import com.internshipradar.profile.Profile;
import com.internshipradar.scoring.MatchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class PostingControllerTest {

    @Autowired TestRestTemplate http;
    @Autowired IngestService ingest;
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

    private PostingController.Page list(String query) {
        matches.rescoreAll();
        return api.get(me, "/api/postings" + query, PostingController.Page.class).getBody();
    }

    @Test
    void listsNewestPostingsFirstWithPaging() {
        ingest.run(new FakeSource("fake:a", List.of(posting("1", "Acme", "Older Intern"))), true);
        clock.advance(Duration.ofHours(1));
        ingest.run(new FakeSource("fake:b", List.of(posting("2", "Globex", "Newer Intern"))), true);

        PostingController.Page page = list("?page=0&size=1&sort=newest");

        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).title()).isEqualTo("Newer Intern");
        assertThat(page.items().get(0).company()).isEqualTo("Globex");
        assertThat(page.items().get(0).sourceId()).isEqualTo("fake:b");

        PostingController.Page second = list("?page=1&size=1&sort=newest");
        assertThat(second.items().get(0).title()).isEqualTo("Older Intern");
    }

    @Test
    void needsALoggedInUser() {
        assertThat(http.getForEntity("/api/postings", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void filtersByCompanyLocationSourceScoreAndNewness() {
        api.saveProfile(me, new Profile("", List.of("Java"), List.of(), null, null, List.of(), List.of(), 70, 10));
        ingest.run(new FakeSource("fake:a", List.of(
                posting("1", "Acme", "Java Intern", "Austin, TX"),
                posting("2", "Globex", "Design Intern", "Boston, MA"))), true);
        Instant afterFirstFetch = clock.instant();
        clock.advance(Duration.ofHours(1));
        ingest.run(new FakeSource("fake:b", List.of(posting("3", "Initech", "Data Intern", "Austin, TX"))), true);

        assertThat(titles(list("?company=acm"))).containsExactly("Java Intern");
        assertThat(titles(list("?location=austin&sort=newest"))).containsExactly("Data Intern", "Java Intern");
        assertThat(titles(list("?source=fake:b"))).containsExactly("Data Intern");
        assertThat(titles(list("?minScore=50"))).containsExactly("Java Intern"); // 80 vs 30 for the others
        assertThat(titles(list("?newSince=" + afterFirstFetch))).containsExactly("Data Intern");
        // Sorted by score by default: the Java posting matches a skill, so it's first.
        assertThat(titles(list("")).get(0)).isEqualTo("Java Intern");
        // % and _ are matched literally, not as wildcards.
        assertThat(list("?company=%25").total()).isZero();
    }

    @Test
    void filtersByWhenAPostingWasPostedAndReportsFreshness() {
        Instant now = clock.instant();
        ingest.run(new FakeSource("fake:a", List.of(
                dated("1", "Fresh Intern", now.minus(Duration.ofHours(5))),
                dated("2", "Last Week Intern", now.minus(Duration.ofDays(5))),
                dated("3", "Old Intern", now.minus(Duration.ofDays(120))),
                posting("4", "Acme", "Undated Intern"))), true); // counts from first seen: now

        assertThat(titles(list("?postedWithinDays=1&sort=newest"))).containsExactly("Undated Intern", "Fresh Intern");
        assertThat(list("?postedWithinDays=30").total()).isEqualTo(3);
        assertThat(list("").total()).isEqualTo(4); // 0 / missing = any time
        assertThat(api.get(me, "/api/postings?postedWithinDays=400", String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        PostingController.Freshness fresh =
                api.get(me, "/api/postings/freshness", PostingController.Freshness.class).getBody();
        assertThat(fresh.postedLastDay()).isEqualTo(2);
        assertThat(fresh.postedLastWeek()).isEqualTo(3);
        assertThat(fresh.lastCheckedAt()).isEqualTo(now);
    }

    private static RawPosting dated(String id, String title, Instant postedAt) {
        return new RawPosting(id, "Acme", title, "New York, NY", "Description", "https://example.com/" + id, postedAt);
    }

    private static List<String> titles(PostingController.Page page) {
        return page.items().stream().map(PostingController.PostingSummary::title).toList();
    }

    @Test
    void rejectsAPageSizeThatIsTooLarge() {
        assertThat(api.get(me, "/api/postings?size=5000", String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
