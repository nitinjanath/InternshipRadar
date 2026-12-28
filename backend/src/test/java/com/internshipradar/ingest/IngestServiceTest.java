package com.internshipradar.ingest;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestClockConfig.MutableClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Acceptance checks for R1 and R2 (idempotent ingest) and the fetch log. */
@IntegrationTest
class IngestServiceTest {

    @Autowired IngestService ingest;
    @Autowired JdbcClient jdbc;
    @Autowired MutableClock clock;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        clock.set(Instant.parse("2027-01-15T12:00:00Z"));
    }

    @Test
    void fetchingTheSameSourceTwiceCreatesNoDuplicatesAndUpdatesLastSeen() {
        FakeSource source = new FakeSource("fake:a", List.of(
                posting("1", "Acme Inc.", "Software Engineering Intern"),
                posting("2", "Acme Inc.", "Data Science Intern")));

        Instant firstRun = clock.instant();
        assertThat(ingest.run(source, true)).isEqualTo(IngestService.Outcome.SUCCESS);
        assertThat(postingCount()).isEqualTo(2);

        clock.advance(Duration.ofMinutes(30));
        Instant secondRun = clock.instant();
        assertThat(ingest.run(source, true)).isEqualTo(IngestService.Outcome.SUCCESS);

        assertThat(postingCount()).isEqualTo(2);
        assertThat(timestamp("SELECT min(first_seen_at) FROM postings")).isEqualTo(firstRun);
        assertThat(timestamp("SELECT min(last_seen_at) FROM postings")).isEqualTo(secondRun);
        // Both postings belong to one company row.
        assertThat(jdbc.sql("SELECT count(*) FROM companies").query(Long.class).single()).isEqualTo(1);
    }

    @Test
    void changedDetailsUpdateTheExistingRow() {
        FakeSource source = new FakeSource("fake:a", List.of(posting("1", "Acme", "SWE Intern")));
        ingest.run(source, true);

        source.setPostings(List.of(posting("1", "Acme", "Software Engineering Intern, Summer 2027")));
        ingest.run(source, true);

        assertThat(postingCount()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT title FROM postings").query(String.class).single())
                .isEqualTo("Software Engineering Intern, Summer 2027");
    }

    @Test
    void theSameExternalIdFromTwoSourcesIsTwoPostings() {
        // Identity is (source, external id), so different sources never collide.
        ingest.run(new FakeSource("fake:a", List.of(posting("1", "Acme", "Intern"))), true);
        ingest.run(new FakeSource("fake:b", List.of(posting("1", "Other", "Intern"))), true);

        assertThat(postingCount()).isEqualTo(2);
    }

    @Test
    void everyFetchIsLoggedWithCounts() {
        FakeSource source = new FakeSource("fake:a", List.of(posting("1", "Acme", "Intern"), posting("2", "Acme", "Intern 2")));
        ingest.run(source, true);
        source.setPostings(List.of(posting("1", "Acme", "Intern"), posting("3", "Acme", "Intern 3")));
        ingest.run(source, true);

        List<String> rows = jdbc.sql("""
                SELECT status || ' ' || fetched || '/' || inserted || '/' || updated FROM fetch_log ORDER BY id
                """).query(String.class).list();
        assertThat(rows).containsExactly("success 2/2/0", "success 2/1/1");
    }

    @Test
    void aDisabledSourceIsNotFetched() {
        FakeSource source = new FakeSource("fake:a", List.of(posting("1", "Acme", "Intern")));

        assertThat(ingest.run(source, false)).isEqualTo(IngestService.Outcome.SKIPPED_DISABLED);
        assertThat(source.fetchCount).isZero();
        assertThat(postingCount()).isZero();
        assertThat(jdbc.sql("SELECT enabled FROM sources WHERE id = 'fake:a'").query(Boolean.class).single()).isFalse();
    }

    private long postingCount() {
        return jdbc.sql("SELECT count(*) FROM postings").query(Long.class).single();
    }

    private Instant timestamp(String sql) {
        return jdbc.sql(sql).query(OffsetDateTime.class).single().toInstant();
    }
}
