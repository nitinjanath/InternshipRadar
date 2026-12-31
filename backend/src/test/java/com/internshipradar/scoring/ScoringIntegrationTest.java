package com.internshipradar.scoring;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.util.Collection;
import java.util.List;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.postings.PostingController;
import com.internshipradar.profile.Profile;
import com.internshipradar.profile.ProfileStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;

/** Acceptance checks for R9 and R10 through the API. */
@IntegrationTest
class ScoringIntegrationTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;
    @Autowired MatchService matches;
    @Autowired JdbcTemplate jdbcTemplate;
    @Autowired TransactionTemplate tx;
    @Autowired ProfileStore profiles;
    @Autowired Clock clock;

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
    void anAccountDeletedWhileScorersPrepareIsSkippedNotAnError() {
        api.saveProfile(me, profile(List.of(), List.of()));
        TestApi.Session other = api.register("other@example.com");
        api.saveProfile(other, profile(List.of(), List.of()));
        long otherId = jdbc.sql("SELECT id FROM users WHERE email = 'other@example.com'").query(Long.class).single();

        // Preparing embeddings can take a minute; this scorer deletes an account during that time.
        Scorer deletesDuringPrepare = new Scorer() {
            @Override
            public boolean prepare(List<Posting> postings, Collection<Profile> forProfiles) {
                jdbc.sql("DELETE FROM users WHERE id = :id").param("id", otherId).update();
                return true;
            }

            @Override
            public ScoreResult score(Profile profile, Posting posting) {
                return new KeywordScorerV1().score(profile, posting);
            }

            @Override
            public String version() {
                return "keyword-v1";
            }
        };
        new MatchService(jdbc, jdbcTemplate, tx, profiles, List.of(deletesDuringPrepare), clock).rescoreAll();

        assertThat(jdbc.sql("SELECT count(*) FROM matches WHERE user_id = :id").param("id", otherId)
                .query(Integer.class).single()).isZero();
        assertThat(scores()).hasSize(3); // my scores were still written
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

    @Test
    void reScoresRunningAtTheSameTimeDontCollide() throws Exception {
        List<com.internshipradar.ingest.RawPosting> many = new java.util.ArrayList<>();
        for (int i = 0; i < 300; i++) {
            many.add(com.internshipradar.ingest.FakeSource.posting("c" + i, "Company " + i, "Java Intern " + i));
        }
        ingest.run(new FakeSource("fake:many", many), true);
        TestApi api = new TestApi(http);
        for (String email : List.of("c1@example.com", "c2@example.com", "c3@example.com")) {
            api.saveProfile(api.register(email), new Profile("Java", List.of("Java"), List.of(), null, null,
                    List.of(), List.of(), 70, 10));
        }
        long expected = jdbc.sql("SELECT count(*) FROM matches").query(Long.class).single();

        // Like startup and the first fetch: several full re-scores at once.
        var start = new java.util.concurrent.CyclicBarrier(4);
        var pool = java.util.concurrent.Executors.newFixedThreadPool(4);
        List<java.util.concurrent.Future<?>> runs = new java.util.ArrayList<>();
        for (int t = 0; t < 4; t++) {
            runs.add(pool.submit(() -> {
                start.await();
                matches.rescoreAll();
                return null;
            }));
        }
        for (var run : runs) {
            run.get(); // throws if a re-score failed, e.g. with a duplicate key
        }
        pool.shutdown();
        assertThat(jdbc.sql("SELECT count(*) FROM matches").query(Long.class).single()).isEqualTo(expected);
    }
}
