package com.internshipradar.postings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.ingest.RawPosting;
import com.internshipradar.profile.Profile;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

/** A posting's details with the skills gap, and "Not interested" hiding it from one user's list only. */
@IntegrationTest
class PostingDetailTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;

    record Page(List<PostingController.PostingSummary> items, long total) {
    }

    @Test
    void detailsShowTheDescriptionScoreAndSkillsGap() {
        DatabaseCleaner.clean(jdbc);
        ingest.run(new FakeSource("fake:a", List.of(new RawPosting("1", "Acme", "Backend Intern", "Remote",
                "Write Java services and deploy them with Kubernetes.", "https://acme.com/1", null))), true);
        TestApi api = new TestApi(http);
        TestApi.Session ada = api.register("ada@example.com");
        api.saveProfile(ada, new Profile("I know Java.", List.of(), List.of(), null, null, List.of(), List.of(), 70, 10));
        long id = jdbc.sql("SELECT id FROM postings").query(Long.class).single();

        var detail = api.get(ada, "/api/postings/" + id, PostingDetailController.Detail.class).getBody();

        assertThat(detail.title()).isEqualTo("Backend Intern");
        assertThat(detail.description()).contains("Kubernetes");
        assertThat(detail.score()).isNotNull();
        assertThat(detail.skills().matched()).containsExactly("Java");
        assertThat(detail.skills().missing()).containsExactly("Kubernetes");
        assertThat(detail.hidden()).isFalse();

        assertThat(api.get(ada, "/api/postings/999999", String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(api.get(null, "/api/postings/" + id, String.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void notInterestedHidesAPostingForThatUserOnly() {
        DatabaseCleaner.clean(jdbc);
        ingest.run(new FakeSource("fake:a", List.of(FakeSource.posting("1", "Acme", "Java Intern"),
                FakeSource.posting("2", "Beta", "Python Intern"))), true);
        TestApi api = new TestApi(http);
        TestApi.Session ada = api.register("ada@example.com");
        TestApi.Session bob = api.register("bob@example.com");
        Profile profile = new Profile("", List.of("Java"), List.of(), null, null, List.of(), List.of(), 70, 10);
        api.saveProfile(ada, profile);
        api.saveProfile(bob, profile);
        long acme = jdbc.sql("SELECT id FROM postings WHERE external_id = '1'").query(Long.class).single();

        assertThat(api.put(ada, "/api/postings/" + acme + "/hidden", null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(api.put(ada, "/api/postings/" + acme + "/hidden", null, String.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT); // hiding twice is fine

        assertThat(titles(api, ada, "/api/postings")).containsExactly("Python Intern");
        assertThat(titles(api, ada, "/api/postings?hiddenOnly=true")).containsExactly("Java Intern");
        assertThat(titles(api, bob, "/api/postings")).containsExactlyInAnyOrder("Java Intern", "Python Intern");

        api.delete(ada, "/api/postings/" + acme + "/hidden");
        assertThat(titles(api, ada, "/api/postings")).containsExactlyInAnyOrder("Java Intern", "Python Intern");

        assertThat(api.put(ada, "/api/postings/999999/hidden", null, String.class).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    private static List<String> titles(TestApi api, TestApi.Session who, String path) {
        return api.get(who, path, Page.class).getBody().items().stream().map(PostingController.PostingSummary::title).toList();
    }
}
