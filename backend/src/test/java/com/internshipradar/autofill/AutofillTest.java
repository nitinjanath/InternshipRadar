package com.internshipradar.autofill;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestAiConfig.FakeDrafter;
import com.internshipradar.TestApi;
import com.internshipradar.profile.Profile;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Autofill: applicant details, the extension token and what it may open, and AI drafts. */
@IntegrationTest
@ExtendWith(OutputCaptureExtension.class)
class AutofillTest {

    static final String RESUME = "Secret resume line: built RoboClub scheduler in Java";

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired FakeDrafter drafter;

    TestApi api;
    TestApi.Session me;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        drafter.reset();
        api = new TestApi(http);
        me = api.register("me@example.com");
    }

    @Test
    void detailsAreSavedAndPrivate() {
        ApplicantDetails mine = details("Ada", "https://linkedin.com/in/ada");
        assertThat(api.put(me, "/api/autofill/details", mine, ApplicantDetails.class).getStatusCode())
                .isEqualTo(HttpStatus.OK);
        assertThat(api.get(me, "/api/autofill/details", ApplicantDetails.class).getBody().firstName()).isEqualTo("Ada");

        TestApi.Session other = api.register("other@example.com");
        assertThat(api.get(other, "/api/autofill/details", ApplicantDetails.class).getBody().firstName()).isEmpty();
    }

    @Test
    void linksMustBeWebLinks() {
        ResponseEntity<String> r = api.put(me, "/api/autofill/details", details("Ada", "javascript:alert(1)"), String.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void theExtensionTokenOpensOnlyTheExtensionEndpoints() {
        api.put(me, "/api/autofill/details", details("Ada", ""), ApplicantDetails.class);
        api.saveProfile(me, new Profile(RESUME, List.of(), List.of(), 2029, "bachelors", List.of(), List.of(), 70, 10));
        String token = newToken();
        assertThat(token).startsWith("irx_");

        ResponseEntity<AutofillController.FillData> fill = bearer(token, HttpMethod.GET,
                "/api/autofill/extension/fill-data", null, AutofillController.FillData.class);
        assertThat(fill.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fill.getBody().email()).isEqualTo("me@example.com");
        assertThat(fill.getBody().details().firstName()).isEqualTo("Ada");
        assertThat(fill.getBody().gradYear()).isEqualTo(2029);

        // The same token is useless anywhere else, so it can't read the resume or the tracker.
        for (String path : List.of("/api/profile", "/api/autofill/details", "/api/postings", "/api/applications")) {
            assertThat(bearer(token, HttpMethod.GET, path, null, String.class).getStatusCode())
                    .as(path).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
    }

    @Test
    void aNewTokenReplacesTheOldOneAndRevokingEndsAccess() {
        String first = newToken();
        String second = newToken();
        assertThat(fillStatus(first)).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(fillStatus(second)).isEqualTo(HttpStatus.OK);
        assertThat(api.get(me, "/api/autofill/token", AutofillController.TokenStatus.class).getBody().connected()).isTrue();

        api.delete(me, "/api/autofill/token");
        assertThat(fillStatus(second)).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(jdbc.sql("SELECT count(*) FROM extension_tokens").query(Integer.class).single()).isZero();
    }

    @Test
    void draftsUseTheResumeAndNeverLogIt(CapturedOutput output) {
        api.put(me, "/api/autofill/details", details("Ada", ""), ApplicantDetails.class);
        api.saveProfile(me, new Profile(RESUME, List.of(), List.of(), 2029, "bachelors", List.of(), List.of(), 70, 10));
        String token = newToken();

        ResponseEntity<AutofillController.Draft> r = bearer(token, HttpMethod.POST, "/api/autofill/extension/draft",
                Map.of("question", "Why Acme? Private question text", "company", "Acme",
                        "jobTitle", "SWE Intern", "jobDescription", "Build rockets"),
                AutofillController.Draft.class);

        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(r.getBody().draft()).isEqualTo("Draft answer for Acme");
        DraftPrompt sent = drafter.prompts.get(0);
        assertThat(sent.resumeText()).isEqualTo(RESUME);
        assertThat(sent.studentSummary()).contains("Name: Ada Lovelace").contains("Graduation year: 2029");
        assertThat(output.getAll()).doesNotContain("RoboClub").doesNotContain("Private question text")
                .doesNotContain(token);
    }

    @Test
    void draftsNeedAResumeAndAConfiguredProvider() {
        ResponseEntity<String> noResume = api.post(me, "/api/autofill/draft", Map.of("question", "Why?"), String.class);
        assertThat(noResume.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(noResume.getBody()).contains("resume");

        drafter.enabled = false;
        ResponseEntity<String> off = api.post(me, "/api/autofill/draft", Map.of("question", "Why?"), String.class);
        assertThat(off.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(api.get(me, "/api/autofill/token", AutofillController.TokenStatus.class).getBody().aiDraftsEnabled())
                .isFalse();
    }

    private static ApplicantDetails details(String first, String linkedin) {
        return new ApplicantDetails(first, "Lovelace", "555-0100", "Austin, TX", linkedin, "", "", "State U",
                "Computer Science", "3.8", true, false);
    }

    private String newToken() {
        return api.post(me, "/api/autofill/token", null, AutofillController.NewToken.class).getBody().token();
    }

    private HttpStatus fillStatus(String token) {
        return (HttpStatus) bearer(token, HttpMethod.GET, "/api/autofill/extension/fill-data", null, String.class)
                .getStatusCode();
    }

    private <T> ResponseEntity<T> bearer(String token, HttpMethod method, String path, Object body, Class<T> type) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        headers.set(HttpHeaders.CONTENT_TYPE, "application/json");
        return http.exchange(path, method, new HttpEntity<>(body, headers), type);
    }
}
