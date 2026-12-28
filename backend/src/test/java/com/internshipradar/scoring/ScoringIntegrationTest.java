package com.internshipradar.scoring;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.postings.PostingController;
import com.internshipradar.profile.Profile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Acceptance checks for R9 and R10 through the API. */
@IntegrationTest
class ScoringIntegrationTest {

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
        ingest.run(new FakeSource("fake:a", List.of(
                posting("1", "Acme", "Java Intern", "New York, NY"),
                posting("2", "Globex", "Sales Intern", "New York, NY"),
                posting("3", "Initech", "Python Intern", "Austin, TX"))), true);
    }

    @Test
    void theSamePostingGetsTheSameScoreOnReRun() {
        api.saveProfile(me, profile(List.of(), List.of()));
        List<Integer> first = scores();

        matches.rescoreAll();
        matches.rescoreAll();

        assertThat(scores()).isEqualTo(first);
    }

    @Test
    void anExcludedKeywordOrTheWrongLocationRemovesAPostingFromResults() {
        api.saveProfile(me, profile(List.of(), List.of()));
        assertThat(titles()).containsExactlyInAnyOrder("Java Intern", "Sales Intern", "Python Intern");

        api.saveProfile(me, profile(List.of(), List.of("sales")));
        assertThat(titles()).containsExactlyInAnyOrder("Java Intern", "Python Intern");

        api.saveProfile(me, profile(List.of("New York"), List.of("sales")));
        assertThat(titles()).containsExactly("Java Intern");
    }

    @Test
    void savingTheProfileImmediatelyReRanks() {
        api.saveProfile(me, new Profile("", List.of("Python"), List.of(), null, null, List.of(), List.of(), 70, 10));
        assertThat(titles().get(0)).isEqualTo("Python Intern");

        api.saveProfile(me, new Profile("", List.of("Java"), List.of(), null, null, List.of(), List.of(), 70, 10));
        assertThat(titles().get(0)).isEqualTo("Java Intern");
    }

    @Test
    void everyMatchStoresItsScorerVersion() {
        api.saveProfile(me, profile(List.of(), List.of()));
        assertThat(jdbc.sql("SELECT DISTINCT scorer_version FROM matches").query(String.class).list())
                .containsExactly("keyword-v1");
    }

    private Profile profile(List<String> locations, List<String> exclude) {
        return new Profile("Java and Python", List.of(), locations, null, null, List.of(), exclude, 70, 10);
    }

    private PostingController.Page page() {
        return api.get(me, "/api/postings", PostingController.Page.class).getBody();
    }

    private List<String> titles() {
        return page().items().stream().map(PostingController.PostingSummary::title).toList();
    }

    private List<Integer> scores() {
        return page().items().stream().map(PostingController.PostingSummary::score).toList();
    }
}
