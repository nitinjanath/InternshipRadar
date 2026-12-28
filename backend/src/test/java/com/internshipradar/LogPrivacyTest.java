package com.internshipradar;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.profile.Profile;
import com.internshipradar.scoring.MatchService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

/** R20: resume text, passwords and session tokens never appear in the logs, even when requests fail. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class LogPrivacyTest {

    static final String RESUME_MARKER = "RESUME-MARKER-7f3a";
    static final String PASSWORD = "PASSWORD-MARKER-91bc";

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;
    @Autowired MatchService matches;

    @Test
    void noLogLineContainsResumeTextPasswordsOrTokens(CapturedOutput output) {
        DatabaseCleaner.clean(jdbc);
        TestApi api = new TestApi(http);
        ingest.run(new FakeSource("fake:a", List.of(posting("1", "Acme", "Java Intern"))), true);

        var registered = api.post(null, "/api/auth/register",
                "{\"email\":\"ada@example.com\",\"password\":\"" + PASSWORD + "\"}", String.class);
        TestApi.Session session = new TestApi.Session(TestApi.sessionCookie(registered));
        String token = session.cookie().substring("radar_session=".length());

        // A normal save and re-score...
        api.saveProfile(session, new Profile("I know Java. " + RESUME_MARKER, List.of("Java"), List.of(), 2029, null,
                List.of(), List.of(), 70, 10));
        matches.rescoreAll();
        // ...a save that fails validation (resume too long), which Spring would normally log with the value...
        var tooLong = api.put(session, "/api/profile", new Profile(RESUME_MARKER + "x".repeat(60_000), List.of(),
                List.of(), null, null, List.of(), List.of(), 70, 10), String.class);
        assertThat(tooLong.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tooLong.getBody()).doesNotContain(RESUME_MARKER);
        // ...broken JSON, and failed logins.
        api.post(session, "/api/auth/login", "{\"email\":\"ada@example.com\",\"password\":\"" + PASSWORD + "x\"}",
                String.class);
        api.post(null, "/api/auth/login", "{\"email\": " + PASSWORD, String.class);

        // Proves the capture really sees the app's logs; otherwise the checks below would pass trivially.
        assertThat(output.getAll()).contains("Fetched fake:a").contains("Re-scored");
        assertThat(output.getAll())
                .doesNotContain(RESUME_MARKER)
                .doesNotContain(PASSWORD)
                .doesNotContain(token);
    }
}
