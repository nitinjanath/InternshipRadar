package com.internshipradar;

import java.util.List;

import com.internshipradar.profile.Profile;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/** Calls the API like the browser does: register or log in, then send the session cookie along. */
public class TestApi {

    /** A logged-in browser: just the "radar_session=..." cookie. */
    public record Session(String cookie) {
    }

    private final TestRestTemplate http;

    public TestApi(TestRestTemplate http) {
        this.http = http;
    }

    public Session register(String email) {
        ResponseEntity<String> response = http.postForEntity("/api/auth/register",
                json(null, "{\"email\":\"" + email + "\",\"password\":\"correct horse battery\"}"), String.class);
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("register failed: " + response);
        }
        return new Session(sessionCookie(response));
    }

    public static String sessionCookie(ResponseEntity<?> response) {
        List<String> setCookie = response.getHeaders().get(HttpHeaders.SET_COOKIE);
        return setCookie.get(0).split(";", 2)[0];
    }

    public <T> ResponseEntity<T> get(Session session, String path, Class<T> type) {
        return http.exchange(path, HttpMethod.GET, json(session, null), type);
    }

    public <T> ResponseEntity<T> put(Session session, String path, Object body, Class<T> type) {
        return http.exchange(path, HttpMethod.PUT, json(session, body), type);
    }

    public <T> ResponseEntity<T> patch(Session session, String path, Object body, Class<T> type) {
        return http.exchange(path, HttpMethod.PATCH, json(session, body), type);
    }

    public <T> ResponseEntity<T> post(Session session, String path, Object body, Class<T> type) {
        return http.exchange(path, HttpMethod.POST, json(session, body), type);
    }

    public ResponseEntity<String> delete(Session session, String path) {
        return http.exchange(path, HttpMethod.DELETE, json(session, null), String.class);
    }

    public Profile saveProfile(Session session, Profile profile) {
        ResponseEntity<Profile> response = put(session, "/api/profile", profile, Profile.class);
        if (!response.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("saving profile failed: " + response);
        }
        return response.getBody();
    }

    private static HttpEntity<Object> json(Session session, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.CONTENT_TYPE, "application/json");
        if (session != null) {
            headers.set(HttpHeaders.COOKIE, session.cookie());
        }
        return new HttpEntity<>(body, headers);
    }
}
