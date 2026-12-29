package com.internshipradar.referral;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.profile.Profile;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

/** GET /api/draft/referral: uses the user's own skills, needs a login, and 404s for unknown postings. */
@IntegrationTest
class ReferralEndpointTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;

    @Test
    void draftsFromThePostingAndTheUsersSkills() {
        DatabaseCleaner.clean(jdbc);
        ingest.run(new FakeSource("fake:a", List.of(posting("1", "Acme", "Java Backend Intern"))), true);
        TestApi api = new TestApi(http);
        TestApi.Session ada = api.register("ada@example.com");
        api.saveProfile(ada, new Profile("", List.of("Java", "Python"), List.of(), null, null, List.of(), List.of(), 70, 10));
        long id = jdbc.sql("SELECT id FROM postings").query(Long.class).single();

        var draft = api.get(ada, "/api/draft/referral?postingId=" + id, ReferralDraft.Draft.class).getBody();
        assertThat(draft.message()).contains("Java Backend Intern role at Acme").contains("I've worked with Java,")
                .doesNotContain("Python");

        assertThat(api.get(ada, "/api/draft/referral?postingId=999999", String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(api.get(null, "/api/draft/referral?postingId=" + id, String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }
}
