package com.internshipradar.scoring.embedding;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.TestEmbeddingConfig.FakeEmbeddings;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.ingest.RawPosting;
import com.internshipradar.profile.Profile;
import com.internshipradar.scoring.MatchService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/** R19: embedding-v2 runs beside keyword-v1, stores posting embeddings once, and steps aside when the provider is down. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class EmbeddingScoringTest {

    static final String RESUME = "RESUME-EMB-5d1c Built machine learning models in Python with PyTorch and pandas";

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;
    @Autowired MatchService matches;
    @Autowired FakeEmbeddings provider;
    @Autowired PostingEmbeddings postingEmbeddings;

    TestApi api;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        postingEmbeddings.clearMemory();
        provider.reset();
        provider.enabled = true;
        api = new TestApi(http);
        ingest.run(new FakeSource("fake:a", List.of(
                new RawPosting("ml", "Acme", "Machine Learning Intern", "New York, NY",
                        "Train machine learning models in Python with PyTorch and pandas", "https://e.com/ml", null),
                new RawPosting("acct", "Acme", "Accounting Intern", "New York, NY",
                        "Reconcile ledgers and prepare tax filings", "https://e.com/acct", null))), true);
    }

    @AfterEach
    void tearDown() {
        provider.reset();
    }

    int score(String version, String title) {
        return jdbc.sql("""
                SELECT m.score FROM matches m JOIN postings p ON p.id = m.posting_id
                WHERE p.title = :title AND m.scorer_version = :version
                """).param("title", title).param("version", version).query(Integer.class).single();
    }

    @Test
    void scoresByMeaningAndStoresPostingEmbeddingsOnce(CapturedOutput output) {
        TestApi.Session ada = api.register("ada@example.com");
        api.saveProfile(ada, new Profile(RESUME, List.of(), List.of(), null, null, List.of(), List.of(), 70, 10));

        assertThat(score("embedding-v2", "Machine Learning Intern")).isGreaterThan(score("embedding-v2", "Accounting Intern"));
        assertThat(jdbc.sql("SELECT count(*) FROM posting_embeddings").query(Long.class).single()).isEqualTo(2);
        String reasons = jdbc.sql("SELECT m.reasons::text FROM matches m JOIN postings p ON p.id = m.posting_id "
                + "WHERE p.title = 'Machine Learning Intern' AND m.scorer_version = 'embedding-v2'").query(String.class).single();
        assertThat(reasons).contains("your resume (similarity");

        // Re-scoring with nothing changed computes no new posting embeddings (the resume one is cached too).
        provider.embedded.clear();
        matches.rescoreAll();
        assertThat(provider.embedded).isEmpty();

        // The same inputs give the same scores (R9).
        int before = score("embedding-v2", "Machine Learning Intern");
        matches.rescoreAll();
        assertThat(score("embedding-v2", "Machine Learning Intern")).isEqualTo(before);

        // The resume is sent to the provider but never logged (R20).
        assertThat(output.getAll()).contains("Computed 2 posting embeddings").doesNotContain("RESUME-EMB-5d1c");
    }

    @Test
    void whenTheProviderFailsKeywordScoresStillUpdateAndOldEmbeddingScoresStay() {
        TestApi.Session ada = api.register("ada@example.com");
        api.saveProfile(ada, new Profile(RESUME, List.of("Python"), List.of(), null, null, List.of(), List.of(), 70, 10));
        int embeddingBefore = score("embedding-v2", "Machine Learning Intern");

        provider.failing = true;
        ingest.run(new FakeSource("fake:a", List.of(
                posting("new", "Beta", "Python Intern"),
                new RawPosting("ml", "Acme", "Machine Learning Intern", "New York, NY",
                        "Train machine learning models in Python with PyTorch and pandas", "https://e.com/ml", null),
                new RawPosting("acct", "Acme", "Accounting Intern", "New York, NY",
                        "Reconcile ledgers and prepare tax filings", "https://e.com/acct", null))), true);
        matches.rescoreAll();

        assertThat(score("keyword-v1", "Python Intern")).isPositive(); // keyword-v1 ran
        assertThat(score("embedding-v2", "Machine Learning Intern")).isEqualTo(embeddingBefore); // kept
        assertThat(jdbc.sql("SELECT count(*) FROM matches WHERE scorer_version = 'embedding-v2'").query(Long.class).single())
                .isEqualTo(2); // the new posting waits until the provider is back
    }

    @Test
    void nonInternshipsAreNotEmbeddedAndKeepTheirKeywordScore() {
        ingest.run(new FakeSource("fake:b", List.of(
                new RawPosting("staff", "Acme", "Staff Software Engineer", "New York, NY",
                        "Lead machine learning platform work in Python", "https://e.com/staff", null))), true);
        TestApi.Session ada = api.register("ada@example.com");
        api.saveProfile(ada, new Profile(RESUME, List.of(), List.of(), null, null, List.of(), List.of(), 70, 10));

        assertThat(jdbc.sql("SELECT count(*) FROM posting_embeddings").query(Long.class).single()).isEqualTo(2);
        assertThat(score("embedding-v2", "Staff Software Engineer")).isEqualTo(score("keyword-v1", "Staff Software Engineer"));
    }

    @Test
    void switchedOffMeansOnlyKeywordScores() {
        provider.enabled = false;
        TestApi.Session ada = api.register("ada@example.com");
        api.saveProfile(ada, new Profile(RESUME, List.of(), List.of(), null, null, List.of(), List.of(), 70, 10));
        assertThat(jdbc.sql("SELECT DISTINCT scorer_version FROM matches").query(String.class).list())
                .containsExactly("keyword-v1");
        assertThat(provider.embedded).isEmpty();
    }
}
