package com.internshipradar.auth;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.autofill.ApplicantDetails;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.profile.Profile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;

/** R18: a user can delete their account, and every row tied to it goes; other users keep theirs. */
@IntegrationTest
class AccountDeletionTest {

    static final String PASSWORD = "correct horse battery"; // what TestApi.register uses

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

    /** A user with data in every user-owned table. */
    TestApi.Session busyUser(String email) {
        TestApi.Session s = api.register(email);
        api.saveProfile(s, new Profile("Java resume", List.of("Java"), List.of(), null, null, List.of(), List.of(), 0, 10));
        long posting = jdbc.sql("SELECT id FROM postings LIMIT 1").query(Long.class).single();
        api.post(s, "/api/applications", Map.of("postingId", posting), String.class);
        api.put(s, "/api/labels/" + posting, Map.of("label", "good"), String.class);
        api.put(s, "/api/postings/" + posting + "/hidden", null, String.class);
        api.put(s, "/api/autofill/details", ApplicantDetails.empty(), String.class);
        api.post(s, "/api/autofill/token", null, String.class);
        long id = jdbc.sql("SELECT id FROM users WHERE email = :e").param("e", email).query(Long.class).single();
        jdbc.sql("INSERT INTO alerts (user_id, posting_id, channel, status, created_at) VALUES (:u, :p, 'email', 'sent', now())")
                .param("u", id).param("p", posting).update();
        return s;
    }

    /** Every table with a user_id column, read from the database so a table added later is covered too. */
    List<String> userTables() {
        return jdbc.sql("""
                SELECT table_name FROM information_schema.columns
                WHERE table_schema = 'public' AND column_name = 'user_id' ORDER BY 1
                """).query(String.class).list();
    }

    long rows(String table, long userId) {
        return jdbc.sql("SELECT count(*) FROM " + table + " WHERE user_id = :u").param("u", userId).query(Long.class).single();
    }

    ResponseEntity<String> deleteAccount(TestApi.Session session, String password) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.CONTENT_TYPE, "application/json");
        if (session != null) {
            headers.set(HttpHeaders.COOKIE, session.cookie());
        }
        return http.exchange("/api/account", HttpMethod.DELETE, new HttpEntity<>(Map.of("password", password), headers), String.class);
    }

    @Test
    void deletingRemovesEveryRowTiedToTheUserAndNothingElse() {
        TestApi.Session ada = busyUser("ada@example.com");
        busyUser("bob@example.com");
        long adaId = jdbc.sql("SELECT id FROM users WHERE email = 'ada@example.com'").query(Long.class).single();
        long bobId = jdbc.sql("SELECT id FROM users WHERE email = 'bob@example.com'").query(Long.class).single();
        List<String> tables = userTables();
        assertThat(tables).contains("profiles", "sessions", "matches", "applications", "alerts", "labels", "hidden_postings",
                "applicant_details", "extension_tokens");
        for (String table : tables) {
            assertThat(rows(table, adaId)).as("Ada has data in " + table + " before").isPositive();
        }

        ResponseEntity<String> response = deleteAccount(ada, PASSWORD);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
        assertThat(jdbc.sql("SELECT count(*) FROM users WHERE id = :u").param("u", adaId).query(Long.class).single()).isZero();
        for (String table : tables) {
            assertThat(rows(table, adaId)).as(table + " has none of Ada's rows").isZero();
            assertThat(rows(table, bobId)).as(table + " keeps Bob's rows").isPositive();
        }
        assertThat(jdbc.sql("SELECT count(*) FROM postings").query(Long.class).single()).isEqualTo(1); // shared data stays

        // The old session is dead, and the email can be used again.
        assertThat(api.get(ada, "/api/profile", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(api.register("ada@example.com")).isNotNull();
    }

    @Test
    void aWrongPasswordOrNoSessionDeletesNothing() {
        TestApi.Session ada = busyUser("ada@example.com");

        ResponseEntity<String> wrong = deleteAccount(ada, "not my password");
        assertThat(wrong.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(wrong.getBody()).contains("not deleted");
        assertThat(deleteAccount(null, PASSWORD).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(jdbc.sql("SELECT count(*) FROM users").query(Long.class).single()).isEqualTo(1);
        assertThat(api.get(ada, "/api/profile", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void theExtensionTokenCantDeleteTheAccount() {
        TestApi.Session ada = busyUser("ada@example.com");
        jdbc.sql("DELETE FROM extension_tokens").update();
        String token = (String) api.post(ada, "/api/autofill/token", null, Map.class).getBody().get("token");

        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.CONTENT_TYPE, "application/json");
        headers.setBearerAuth(token);
        var response = http.exchange("/api/account", HttpMethod.DELETE,
                new HttpEntity<>(Map.of("password", PASSWORD), headers), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(jdbc.sql("SELECT count(*) FROM users").query(Long.class).single()).isEqualTo(1);
    }
}
