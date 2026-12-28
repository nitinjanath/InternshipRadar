package com.internshipradar.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;

/** R7: accounts with email and bcrypt-hashed passwords, and cookie sessions. */
@IntegrationTest
class AuthTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;

    TestApi api;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        api = new TestApi(http);
    }

    @Test
    void registerGivesASecureSessionCookieThatWorks() {
        ResponseEntity<String> response = register("Ada@Example.com", "correct horse battery");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String setCookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).startsWith("radar_session=").contains("HttpOnly").contains("SameSite=Strict");

        TestApi.Session session = new TestApi.Session(TestApi.sessionCookie(response));
        ResponseEntity<AuthController.Me> me = api.get(session, "/api/auth/me", AuthController.Me.class);
        assertThat(me.getBody().email()).isEqualTo("ada@example.com"); // stored lower-case
    }

    @Test
    void passwordsAreStoredAsBcryptAndTokensAsHashes() {
        ResponseEntity<String> response = register("ada@example.com", "correct horse battery");
        String token = TestApi.sessionCookie(response).substring("radar_session=".length());

        String hash = jdbc.sql("SELECT password_hash FROM users").query(String.class).single();
        assertThat(hash).startsWith("$2a$").doesNotContain("correct horse battery");
        String storedToken = jdbc.sql("SELECT token_hash FROM sessions").query(String.class).single();
        assertThat(storedToken).isNotEqualTo(token).isEqualTo(SessionStore.hash(token));
    }

    @Test
    void theSameEmailCantRegisterTwice() {
        register("ada@example.com", "correct horse battery");
        assertThat(register("ADA@example.com", "another password").getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void loginChecksThePassword() {
        register("ada@example.com", "correct horse battery");

        assertThat(login("ada@example.com", "correct horse battery").getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(login("ada@example.com", "wrong password").getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(login("nobody@example.com", "correct horse battery").getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void weakOrMalformedInputIsRejected() {
        assertThat(register("not-an-email", "correct horse battery").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(register("ada@example.com", "short").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void logoutEndsTheSession() {
        TestApi.Session session = api.register("ada@example.com");
        assertThat(api.get(session, "/api/auth/me", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> logout = api.post(session, "/api/auth/logout", null, String.class);
        assertThat(logout.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");

        assertThat(api.get(session, "/api/auth/me", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void privateEndpointsNeedALogin() {
        assertThat(http.getForEntity("/api/profile", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(http.getForEntity("/api/postings", String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(api.get(new TestApi.Session("radar_session=made-up"), "/api/profile", String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(http.getForEntity("/api/health", String.class).getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private ResponseEntity<String> register(String email, String password) {
        return api.post(null, "/api/auth/register", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}",
                String.class);
    }

    private ResponseEntity<String> login(String email, String password) {
        return api.post(null, "/api/auth/login", "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}",
                String.class);
    }
}
