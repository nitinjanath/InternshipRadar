package com.internshipradar.postings;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.health.HealthController;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.profile.Profile;
import com.internshipradar.scoring.MatchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The third source: POST /api/postings adds a posting by hand. */
@IntegrationTest
class ManualPostingTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;
    @Autowired MatchService matches;

    TestApi api;
    TestApi.Session me;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        api = new TestApi(http);
        me = api.register("me@example.com");
        api.saveProfile(me, new Profile("", List.of("Java"), List.of(), null, null, List.of(), List.of(), 70, 10));
    }

    @Test
    void anAddedPostingAppearsScoredInTheList() {
        ResponseEntity<ManualPostingController.Added> response = add("Acme", "Java Developer Intern",
                "https://acme.example/jobs/42");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody().visible()).isTrue();

        PostingController.PostingSummary item = list().items().get(0);
        assertThat(item.title()).isEqualTo("Java Developer Intern");
        assertThat(item.sourceId()).isEqualTo("manual");
        assertThat(item.source()).isEqualTo("Added by hand");
        assertThat(item.internship()).isTrue();
        assertThat(item.score()).isGreaterThan(50);
        assertThat(item.reasons()).anyMatch(r -> r.contains("Java"));
    }

    @Test
    void aTitleWithoutInternStillCountsBecauseTheUserAddedItOnPurpose() {
        add("Acme", "Software Engineer, Summer Program", "https://acme.example/jobs/7");
        assertThat(list().items()).extracting(PostingController.PostingSummary::internship).containsExactly(true);
    }

    @Test
    void addingTheSameUrlTwiceUpdatesInsteadOfDuplicating() {
        long first = add("Acme", "Java Intern", "https://acme.example/jobs/1").getBody().id();
        long second = add("Acme", "Java Intern (Summer 2027)", "https://acme.example/jobs/1").getBody().id();

        assertThat(second).isEqualTo(first);
        assertThat(list().items()).extracting(PostingController.PostingSummary::title)
                .containsExactly("Java Intern (Summer 2027)");
    }

    @Test
    void aPostingAlreadyListedByAnotherSourceIsShownOnce() {
        ingest.run(new FakeSource("fake:a", List.of(posting("1", "Acme", "Java Intern", "New York, NY"))), true);
        matches.rescoreAll(); // the scheduler does this after every fetch

        var added = api.post(me, "/api/postings", Map.of("company", "ACME", "title", "Java Intern",
                "location", "New York, NY", "url", "https://acme.example/jobs/1"),
                ManualPostingController.Added.class).getBody();

        assertThat(added.visible()).isFalse();
        assertThat(list().items()).extracting(PostingController.PostingSummary::sourceId).containsExactly("fake:a");
    }

    @Test
    void invalidInputIsRejectedAndLoginIsRequired() {
        assertThat(add("", "Intern", "https://acme.example/x").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(add("Acme", "Intern", "javascript:alert(1)").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(api.post(null, "/api/postings", Map.of("company", "Acme", "title", "Intern",
                "url", "https://acme.example/x"), String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(jdbc.sql("SELECT count(*) FROM postings").query(Integer.class).single()).isZero();
    }

    @Test
    void theManualSourceIsNeverReportedStale() {
        add("Acme", "Java Intern", "https://acme.example/jobs/1");
        HealthController.HealthResponse health = http.getForObject("/api/health", HealthController.HealthResponse.class);
        assertThat(health.sources()).singleElement().satisfies(s -> {
            assertThat(s.id()).isEqualTo("manual");
            assertThat(s.stale()).isFalse();
        });
    }

    private ResponseEntity<ManualPostingController.Added> add(String company, String title, String url) {
        return api.post(me, "/api/postings", Map.of("company", company, "title", title, "url", url),
                ManualPostingController.Added.class);
    }

    private PostingController.Page list() {
        return api.get(me, "/api/postings", PostingController.Page.class).getBody();
    }
}
