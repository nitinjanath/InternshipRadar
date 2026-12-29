package com.internshipradar.labels;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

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
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

/** R16: users label postings good or bad fit; labels are private and show in their own list. */
@IntegrationTest
class LabelTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;

    TestApi api;
    TestApi.Session ada;
    TestApi.Session bob;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        api = new TestApi(http);
        List<com.internshipradar.ingest.RawPosting> postings = new java.util.ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            postings.add(posting(String.valueOf(i), "Company " + i, "Software Intern " + i));
        }
        ingest.run(new FakeSource("fake:a", postings), true);
        ada = api.register("ada@example.com");
        bob = api.register("bob@example.com");
        for (TestApi.Session s : List.of(ada, bob)) {
            api.saveProfile(s, new Profile("Java", List.of("Java"), List.of(), null, null, List.of(), List.of(), 70, 10));
        }
    }

    long postingId(String title) {
        return jdbc.sql("SELECT id FROM postings WHERE title = :t").param("t", title).query(Long.class).single();
    }

    PostingController.Page list(TestApi.Session s, String query) {
        return api.get(s, "/api/postings?size=50" + query, PostingController.Page.class).getBody();
    }

    @Test
    void labelsAreSavedChangedClearedAndPrivate() {
        long first = postingId("Software Intern 1");
        long second = postingId("Software Intern 2");
        assertThat(api.put(ada, "/api/labels/" + first, Map.of("label", "good"), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NO_CONTENT);
        api.put(ada, "/api/labels/" + second, Map.of("label", "good"), String.class);
        api.put(ada, "/api/labels/" + second, Map.of("label", "bad"), String.class); // changing your mind replaces it

        assertThat(api.get(ada, "/api/labels/summary", LabelController.Summary.class).getBody())
                .isEqualTo(new LabelController.Summary(1, 1));
        assertThat(list(ada, "").items()).filteredOn(p -> p.id() == second).first()
                .extracting(PostingController.PostingSummary::label).isEqualTo("bad");

        // Bob sees none of Ada's labels.
        assertThat(api.get(bob, "/api/labels/summary", LabelController.Summary.class).getBody())
                .isEqualTo(new LabelController.Summary(0, 0));
        assertThat(list(bob, "").items()).allSatisfy(p -> assertThat(p.label()).isNull());

        api.delete(ada, "/api/labels/" + second);
        assertThat(api.get(ada, "/api/labels/summary", LabelController.Summary.class).getBody())
                .isEqualTo(new LabelController.Summary(1, 0));
    }

    @Test
    void badRequestsAreRejected() {
        long first = postingId("Software Intern 1");
        assertThat(api.put(ada, "/api/labels/" + first, Map.of("label", "maybe"), String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(api.put(ada, "/api/labels/999999", Map.of("label", "good"), String.class).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(api.put(null, "/api/labels/" + first, Map.of("label", "good"), String.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void unlabeledFilterAndShuffledOrderHelpLabelingAFairSample() {
        api.put(ada, "/api/labels/" + postingId("Software Intern 3"), Map.of("label", "good"), String.class);

        assertThat(list(ada, "&unlabeledOnly=true").total()).isEqualTo(11);

        List<Long> shuffled = list(ada, "&sort=shuffled").items().stream().map(PostingController.PostingSummary::id).toList();
        List<Long> again = list(ada, "&sort=shuffled").items().stream().map(PostingController.PostingSummary::id).toList();
        List<Long> byId = shuffled.stream().sorted().toList();
        assertThat(shuffled).hasSize(12).isEqualTo(again).isNotEqualTo(byId);
        // Pages of the shuffled order don't overlap.
        var page1 = api.get(ada, "/api/postings?size=5&page=0&sort=shuffled", PostingController.Page.class).getBody();
        var page2 = api.get(ada, "/api/postings?size=5&page=1&sort=shuffled", PostingController.Page.class).getBody();
        assertThat(page1.items()).extracting(PostingController.PostingSummary::id)
                .doesNotContainAnyElementsOf(page2.items().stream().map(PostingController.PostingSummary::id).toList());
    }
}
