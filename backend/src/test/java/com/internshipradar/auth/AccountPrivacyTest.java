package com.internshipradar.auth;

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

/** R7: another user can't read my data. R18 (database side): deleting a user removes everything tied to them. */
@IntegrationTest
class AccountPrivacyTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;

    TestApi api;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        api = new TestApi(http);
        ingest.run(new FakeSource("fake:a", List.of(posting("1", "Acme", "Java Intern"))), true);
    }

    @Test
    void anotherUserCantReadMyProfileOrMatches() {
        TestApi.Session ada = api.register("ada@example.com");
        TestApi.Session bob = api.register("bob@example.com");
        api.saveProfile(ada, new Profile("ADA-SECRET-RESUME", List.of("Java"), List.of(), 2029, null,
                List.of(), List.of(), 70, 10));

        Profile bobsView = api.get(bob, "/api/profile", Profile.class).getBody();
        assertThat(bobsView.resumeText()).isEmpty();
        assertThat(bobsView.skills()).isEmpty();

        PostingController.Page bobsList = api.get(bob, "/api/postings", PostingController.Page.class).getBody();
        assertThat(bobsList.hasProfile()).isFalse();
        assertThat(bobsList.items()).isEmpty();

        PostingController.Page adasList = api.get(ada, "/api/postings", PostingController.Page.class).getBody();
        assertThat(adasList.items()).hasSize(1);
    }

    @Test
    void deletingAUserRemovesAllTheirRows() {
        TestApi.Session ada = api.register("ada@example.com");
        TestApi.Session bob = api.register("bob@example.com");
        api.saveProfile(ada, Profile.empty());
        api.saveProfile(bob, Profile.empty());
        for (TestApi.Session s : List.of(ada, bob)) {
            api.put(s, "/api/autofill/details", com.internshipradar.autofill.ApplicantDetails.empty(), String.class);
            api.post(s, "/api/autofill/token", null, String.class);
            long posting = jdbc.sql("SELECT id FROM postings LIMIT 1").query(Long.class).single();
            api.put(s, "/api/labels/" + posting, java.util.Map.of("label", "good"), String.class);
        }

        jdbc.sql("DELETE FROM users WHERE email = 'ada@example.com'").update();

        for (String table : List.of("sessions", "profiles", "matches", "applicant_details", "extension_tokens", "labels")) {
            long adaRows = jdbc.sql("SELECT count(*) FROM " + table
                    + " t WHERE NOT EXISTS (SELECT 1 FROM users u WHERE u.id = t.user_id)").query(Long.class).single();
            assertThat(adaRows).as(table).isZero();
            long bobRows = jdbc.sql("SELECT count(*) FROM " + table).query(Long.class).single();
            assertThat(bobRows).as(table + " keeps Bob's rows").isPositive();
        }
    }
}
