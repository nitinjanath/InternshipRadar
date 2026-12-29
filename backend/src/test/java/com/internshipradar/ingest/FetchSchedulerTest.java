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

/** Acceptance check for R6: a failing source doesn't stop others, backoff grows, failures are logged. */
@IntegrationTest
class FetchSchedulerTest {

    @Autowired IngestService ingest;
    @Autowired SourceRegistry registry;
    @Autowired com.internshipradar.scoring.MatchService matches;
    @Autowired com.internshipradar.alerts.AlertService alerts;
    @Autowired JdbcClient jdbc;
    @Autowired MutableClock clock;

    FetchScheduler scheduler;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        clock.set(Instant.parse("2027-01-15T12:00:00Z"));
        // The scheduled bean is switched off in tests; build one by hand and call runAll directly.
        scheduler = new FetchScheduler(registry, ingest, matches, alerts);
    }

    @Test
    void aFailingSourceDoesNotStopTheOthersAndBacksOffLongerEachTime() {
        FakeSource broken = FakeSource.failing("fake:broken", "HTTP 503 from example.com");
        FakeSource good = new FakeSource("fake:good", List.of(posting("1", "Acme", "Intern")));
        List<SourceRegistry.Entry> sources = List.of(
                new SourceRegistry.Entry(broken, true),
                new SourceRegistry.Entry(good, true));

        // Run 1 at 12:00: broken fails, good still runs.
        scheduler.runAll(sources);
        assertThat(jdbc.sql("SELECT count(*) FROM postings").query(Long.class).single()).isEqualTo(1);
        assertThat(failures("fake:broken")).isEqualTo(1);
        Duration firstWait = Duration.between(clock.instant(), nextAttempt("fake:broken"));
        assertThat(firstWait).isEqualTo(Duration.ofMinutes(15));

        // Run 2 at 12:05: broken is still backing off, so it isn't even tried.
        clock.advance(Duration.ofMinutes(5));
        scheduler.runAll(sources);
        assertThat(broken.fetchCount).isEqualTo(1);

        // Run 3 at 12:20: backoff is over, broken fails again and now waits twice as long.
        clock.advance(Duration.ofMinutes(15));
        scheduler.runAll(sources);
        assertThat(broken.fetchCount).isEqualTo(2);
        assertThat(failures("fake:broken")).isEqualTo(2);
        Duration secondWait = Duration.between(clock.instant(), nextAttempt("fake:broken"));
        assertThat(secondWait).isEqualTo(Duration.ofMinutes(30));
        assertThat(good.fetchCount).isEqualTo(3);

        // The failures are in the fetch log with the error message and the raw response.
        List<String> errors = jdbc.sql("""
                SELECT error FROM fetch_log WHERE source_id = 'fake:broken' AND status = 'failed' ORDER BY id
                """).query(String.class).list();
        assertThat(errors).containsExactly("HTTP 503 from example.com", "HTTP 503 from example.com");
        assertThat(jdbc.sql("SELECT raw_response FROM fetch_log WHERE source_id = 'fake:broken' LIMIT 1")
                .query(String.class).single()).contains("raw error page");
    }

    @Test
    void anUnexpectedExceptionIsTreatedAsAFailureOfThatSourceOnly() {
        PostingSource buggy = new PostingSource() {
            @Override public String id() { return "fake:buggy"; }
            @Override public List<RawPosting> fetch() { throw new IllegalStateException("bug in parser"); }
        };
        FakeSource good = new FakeSource("fake:good", List.of(posting("1", "Acme", "Intern")));

        scheduler.runAll(List.of(new SourceRegistry.Entry(buggy, true), new SourceRegistry.Entry(good, true)));

        assertThat(failures("fake:buggy")).isEqualTo(1);
        assertThat(good.fetchCount).isEqualTo(1);
    }

    @Test
    void successResetsTheFailureCount() {
        FakeSource source = FakeSource.failing("fake:flaky", "timeout");
        scheduler.runAll(List.of(new SourceRegistry.Entry(source, true)));
        assertThat(failures("fake:flaky")).isEqualTo(1);

        FakeSource recovered = new FakeSource("fake:flaky", List.of(posting("1", "Acme", "Intern")));
        clock.advance(Duration.ofMinutes(16));
        scheduler.runAll(List.of(new SourceRegistry.Entry(recovered, true)));

        assertThat(failures("fake:flaky")).isZero();
        assertThat(jdbc.sql("SELECT next_attempt_at FROM sources WHERE id = 'fake:flaky'")
                .query(OffsetDateTime.class).optional()).isEmpty();
    }

    private int failures(String id) {
        return jdbc.sql("SELECT consecutive_failures FROM sources WHERE id = :id").param("id", id)
                .query(Integer.class).single();
    }

    private Instant nextAttempt(String id) {
        return jdbc.sql("SELECT next_attempt_at FROM sources WHERE id = :id").param("id", id)
                .query(OffsetDateTime.class).single().toInstant();
    }
}
