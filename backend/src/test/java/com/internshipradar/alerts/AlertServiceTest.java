package com.internshipradar.alerts;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.TestClockConfig.MutableClock;
import com.internshipradar.TestMailConfig.RecordingMailer;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.ingest.RawPosting;
import com.internshipradar.profile.Profile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Acceptance check for R14: one alert per posting, threshold and daily cap respected, even when runs overlap. */
@IntegrationTest
class AlertServiceTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;
    @Autowired AlertService alerts;
    @Autowired RecordingMailer mailer;
    @Autowired MutableClock clock;

    TestApi api;
    TestApi.Session me;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        mailer.reset();
        clock.set(Instant.parse("2027-01-15T12:00:00Z"));
        api = new TestApi(http);
        me = api.register("me@example.com");
        // 15 internships, all new today.
        List<RawPosting> fifteen = new ArrayList<>();
        for (int i = 1; i <= 15; i++) {
            fifteen.add(posting(String.valueOf(i), "Company " + i, "Software Engineer Intern " + i));
        }
        ingest.run(new FakeSource("fake:a", fifteen), true);
    }

    @Test
    void twoConcurrentRunsSendEachPostingOnceAndRespectTheDailyCap() throws Exception {
        saveProfile(0, 10); // threshold 0: every posting qualifies, so only the cap of 10 limits
        mailer.delay(200);   // keep the first run busy sending while the second one starts

        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Integer>> runs = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                runs.add(pool.submit(() -> {
                    start.await();
                    return alerts.runAll();
                }));
            }
            int total = runs.get(0).get() + runs.get(1).get();
            assertThat(total).isEqualTo(10);
        } finally {
            pool.shutdown();
        }

        List<String> alertedTitles = alertedTitles();
        assertThat(alertedTitles).hasSize(10).doesNotHaveDuplicates();
        assertThat(alertRows("sent")).isEqualTo(10);
        assertThat(mailer.sent()).allSatisfy(m -> assertThat(m.to()).isEqualTo("me@example.com"));
    }

    @Test
    void theCapResetsTheNextDayAndNoPostingIsEverAlertedTwice() {
        saveProfile(0, 10);

        assertThat(alerts.runAll()).isEqualTo(10);
        assertThat(alerts.runAll()).isZero(); // same day: cap reached

        clock.advance(Duration.ofDays(1));
        assertThat(alerts.runAll()).isEqualTo(5); // only the 5 not yet alerted
        assertThat(alerts.runAll()).isZero();

        assertThat(alertedTitles()).hasSize(15).doesNotHaveDuplicates();
    }

    @Test
    void onlyPostingsAtOrAboveTheThresholdAreAlerted() {
        // Only the posting whose title mentions Java gets the skill points that lift it over the threshold.
        ingest.run(new FakeSource("fake:b", List.of(posting("java", "Acme", "Java Developer Intern"))), true);
        api.saveProfile(me, new Profile("", List.of("Java"), List.of(), null, null, List.of(), List.of(), 0, 10));
        int javaScore = score("Java Developer Intern");
        int otherBest = jdbc.sql("""
                SELECT max(m.score) FROM matches m JOIN postings p ON p.id = m.posting_id
                WHERE p.title <> 'Java Developer Intern'
                """).query(Integer.class).single();
        assertThat(javaScore).isGreaterThan(otherBest);

        saveProfile(javaScore, 10, List.of("Java"));
        alerts.runAll();

        assertThat(alertedTitles()).containsExactly("Java Developer Intern");
        assertThat(mailer.sent().get(0).subject()).contains("Java Developer Intern").contains("Acme");
    }

    @Test
    void aCapOfZeroTurnsAlertsOffAndOldPostingsAreNotAlerted() {
        saveProfile(0, 0);
        assertThat(alerts.runAll()).isZero();

        // Postings first seen more than 3 days ago are not "new" any more.
        saveProfile(0, 10);
        clock.advance(Duration.ofDays(4));
        assertThat(alerts.runAll()).isZero();
        assertThat(mailer.sent()).isEmpty();
    }

    @Test
    void aNewSourcesOldPostingsAreNotAlerted() {
        // Found today, but the company posted it two months ago: not news to anyone.
        ingest.run(new FakeSource("fake:new", List.of(new RawPosting("old", "Oldco", "Software Engineer Intern",
                "New York, NY", "Description", "https://example.com/old", clock.instant().minus(Duration.ofDays(60))))),
                true);
        saveProfile(0, 20);

        assertThat(alerts.runAll()).isEqualTo(15);
        assertThat(mailer.sent().get(0).body()).doesNotContain("Oldco");
    }

    @Test
    void postingsIAlreadyTrackAreNotAlerted() {
        long first = jdbc.sql("SELECT id FROM postings WHERE external_id = '1'").query(Long.class).single();
        api.post(me, "/api/applications", java.util.Map.of("postingId", first, "status", "applied"), String.class);
        saveProfile(0, 20);

        assertThat(alerts.runAll()).isEqualTo(14);
        assertThat(alertedTitles()).doesNotContain("Software Engineer Intern 1");
    }

    @Test
    void aFailedSendIsRecordedAndNotRetried() {
        saveProfile(0, 3);
        mailer.failWith(new IllegalStateException("SMTP server not reachable"));

        assertThat(alerts.runAll()).isZero();
        assertThat(alertRows("failed")).isEqualTo(3);

        // Failed alerts don't use up the cap, but the same postings are never tried again.
        mailer.reset();
        assertThat(alerts.runAll()).isEqualTo(3);
        assertThat(alertRows("sent")).isEqualTo(3);
        assertThat(jdbc.sql("SELECT count(DISTINCT posting_id) FROM alerts").query(Integer.class).single())
                .isEqualTo(6);
    }

    @Test
    void anotherUsersAlertsAreSeparate() {
        saveProfile(0, 2);
        TestApi.Session other = api.register("other@example.com");
        api.saveProfile(other, new Profile("", List.of(), List.of(), null, null, List.of(), List.of(), 0, 2));

        assertThat(alerts.runAll()).isEqualTo(4);
        assertThat(mailer.sent()).extracting(RecordingMailer.Sent::to)
                .containsExactlyInAnyOrder("me@example.com", "other@example.com");
    }

    private void saveProfile(int threshold, int cap) {
        saveProfile(threshold, cap, List.of());
    }

    private void saveProfile(int threshold, int cap, List<String> skills) {
        api.saveProfile(me, new Profile("", skills, List.of(), null, null, List.of(), List.of(), threshold, cap));
    }

    private int score(String title) {
        return jdbc.sql("SELECT m.score FROM matches m JOIN postings p ON p.id = m.posting_id WHERE p.title = :t")
                .param("t", title).query(Integer.class).single();
    }

    private int alertRows(String status) {
        return jdbc.sql("SELECT count(*) FROM alerts WHERE status = :s").param("s", status)
                .query(Integer.class).single();
    }

    /** The titles listed in every email sent so far (each posting line starts with its score). */
    private List<String> alertedTitles() {
        Pattern line = Pattern.compile("(?m)^\\d+  (.+) at .+$");
        List<String> titles = new ArrayList<>();
        for (RecordingMailer.Sent sent : mailer.sent()) {
            Matcher m = line.matcher(sent.body());
            while (m.find()) {
                titles.add(m.group(1));
            }
        }
        return titles;
    }
}
