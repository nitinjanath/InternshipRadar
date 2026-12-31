package com.internshipradar.applications;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.TestClockConfig.MutableClock;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.postings.PostingController;
import com.internshipradar.profile.Profile;
import com.internshipradar.scoring.MatchService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Acceptance checks for R12 (tracker) and R13 (funnel on a small seeded dataset). */
@IntegrationTest
class ApplicationTrackerTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;
    @Autowired MatchService matches;
    @Autowired MutableClock clock;

    TestApi api;
    TestApi.Session me;
    List<Long> postingIds;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        clock.set(Instant.parse("2027-01-15T12:00:00Z"));
        api = new TestApi(http);
        me = api.register("me@example.com");
        ingest.run(new FakeSource("fake:a", List.of(
                posting("1", "Acme", "Intern 1"), posting("2", "Acme", "Intern 2"), posting("3", "Acme", "Intern 3"),
                posting("4", "Acme", "Intern 4"), posting("5", "Acme", "Intern 5"), posting("6", "Acme", "Intern 6"),
                posting("7", "Acme", "Intern 7"))), true);
        postingIds = jdbc.sql("SELECT id FROM postings ORDER BY external_id").query(Long.class).list();
    }

    // ---- R12 ----

    @Test
    void statusChangesAreSaved() {
        Application created = create(postingIds.get(0));
        assertThat(created.status()).isEqualTo("saved");
        assertThat(created.title()).isEqualTo("Intern 1");

        patch(created.id(), Map.of("status", "applied", "appliedOn", "2027-01-15", "followUpOn", "2027-01-22"));
        clock.advance(Duration.ofDays(3));
        patch(created.id(), Map.of("status", "interviewing", "notes", "Phone screen with Sam on Tuesday"));

        Application saved = list().get(0);
        assertThat(saved.status()).isEqualTo("interviewing");
        assertThat(saved.appliedOn()).isEqualTo(LocalDate.parse("2027-01-15"));
        assertThat(saved.followUpOn()).isEqualTo(LocalDate.parse("2027-01-22")); // not sent, so unchanged
        assertThat(saved.notes()).isEqualTo("Phone screen with Sam on Tuesday");
        assertThat(saved.respondedAt()).isEqualTo(clock.instant());
    }

    @Test
    void nullClearsADateAndMissingFieldsStayTheSame() {
        Application a = create(postingIds.get(0));
        patch(a.id(), Map.of("followUpOn", "2027-02-01", "notes", "keep me"));

        var body = new java.util.HashMap<String, Object>();
        body.put("followUpOn", null);
        Application after = api.<Application>patch(me, "/api/applications/" + a.id(), body, Application.class).getBody();

        assertThat(after.followUpOn()).isNull();
        assertThat(after.notes()).isEqualTo("keep me");
        assertThat(after.status()).isEqualTo("saved");
    }

    @Test
    void badInputIsRejected() {
        Application a = create(postingIds.get(0));
        assertThat(api.patch(me, "/api/applications/" + a.id(), Map.of("status", "ghosted"), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(api.patch(me, "/api/applications/" + a.id(), Map.of("appliedOn", "yesterday"), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(api.post(me, "/api/applications", Map.of("postingId", postingIds.get(0)), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.CONFLICT); // already tracked
        assertThat(api.post(me, "/api/applications", Map.of("postingId", 999_999), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void anotherUserCantSeeOrChangeMyApplications() {
        Application mine = create(postingIds.get(0));
        TestApi.Session other = api.register("other@example.com");

        assertThat(api.get(other, "/api/applications", Application[].class).getBody()).isEmpty();
        assertThat(api.patch(other, "/api/applications/" + mine.id(), Map.of("status", "withdrawn"), String.class)
                .getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(list().get(0).status()).isEqualTo("saved");

        assertThat(api.get(other, "/api/stats/funnel", FunnelController.Funnel.class).getBody().total()).isZero();
    }

    @Test
    void trackedPostingsLeaveTheMatchesListAndComeBackWhenUntracked() {
        api.saveProfile(me, Profile.empty());
        Application a = create(postingIds.get(2));
        patch(a.id(), Map.of("status", "applied"));
        matches.rescoreAll();

        // Gone from the matches list: it lives on the Applications tab now.
        PostingController.Page page = api.get(me, "/api/postings?size=50", PostingController.Page.class).getBody();
        assertThat(page.total()).isEqualTo(6);
        assertThat(page.items()).noneMatch(p -> p.id() == postingIds.get(2));

        // Rating mode asks for tracked postings too, with their status.
        PostingController.Page all = api.get(me, "/api/postings?size=50&includeTracked=true",
                PostingController.Page.class).getBody();
        assertThat(all.items()).filteredOn(p -> p.id() == postingIds.get(2))
                .singleElement().extracting(PostingController.PostingSummary::applicationStatus).isEqualTo("applied");

        // Untracking (Undo) puts it back; another user can't untrack mine.
        TestApi.Session other = api.register("other@example.com");
        assertThat(api.delete(other, "/api/applications/" + a.id()).getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(api.delete(me, "/api/applications/" + a.id()).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(list()).isEmpty();
        assertThat(api.get(me, "/api/postings?size=50", PostingController.Page.class).getBody().total()).isEqualTo(7);
    }

    // ---- R13 ----

    @Test
    void funnelNumbersMatchASeededDataset() {
        // 7 applications:
        //   saved                                   ×1  (not submitted)
        //   applied                                 ×2
        //   interviewing                            ×1  (response)
        //   offer                                   ×1  (response)
        //   rejected                                ×1  (response)
        //   interviewing → withdrawn                ×1  (response: heard back before withdrawing)
        create(postingIds.get(0));
        patch(create(postingIds.get(1)).id(), Map.of("status", "applied"));
        patch(create(postingIds.get(2)).id(), Map.of("status", "applied"));
        patch(create(postingIds.get(3)).id(), Map.of("status", "interviewing"));
        patch(create(postingIds.get(4)).id(), Map.of("status", "offer"));
        patch(create(postingIds.get(5)).id(), Map.of("status", "rejected"));
        long w = create(postingIds.get(6)).id();
        patch(w, Map.of("status", "interviewing"));
        patch(w, Map.of("status", "withdrawn"));

        FunnelController.Funnel funnel = api.get(me, "/api/stats/funnel", FunnelController.Funnel.class).getBody();

        assertThat(funnel.counts()).containsExactly(
                Map.entry("saved", 1L), Map.entry("applied", 2L), Map.entry("interviewing", 1L),
                Map.entry("offer", 1L), Map.entry("rejected", 1L), Map.entry("withdrawn", 1L));
        assertThat(funnel.total()).isEqualTo(7);
        assertThat(funnel.submitted()).isEqualTo(6);
        assertThat(funnel.responded()).isEqualTo(4);
        assertThat(funnel.responseRate()).isEqualTo(4.0 / 6);
    }

    @Test
    void correctingAMisclickRemovesTheResponse() {
        long id = create(postingIds.get(0)).id();
        patch(id, Map.of("status", "rejected"));
        patch(id, Map.of("status", "applied"));

        FunnelController.Funnel funnel = api.get(me, "/api/stats/funnel", FunnelController.Funnel.class).getBody();
        assertThat(funnel.responded()).isZero();
        assertThat(funnel.responseRate()).isEqualTo(0.0);
    }

    @Test
    void anEmptyFunnelHasNoRate() {
        FunnelController.Funnel funnel = api.get(me, "/api/stats/funnel", FunnelController.Funnel.class).getBody();
        assertThat(funnel.total()).isZero();
        assertThat(funnel.responseRate()).isNull();
    }

    private Application create(long postingId) {
        ResponseEntity<Application> r = api.post(me, "/api/applications", Map.of("postingId", postingId), Application.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return r.getBody();
    }

    private Application patch(long id, Map<String, Object> body) {
        ResponseEntity<Application> r = api.patch(me, "/api/applications/" + id, body, Application.class);
        assertThat(r.getStatusCode()).isEqualTo(HttpStatus.OK);
        return r.getBody();
    }

    private List<Application> list() {
        return List.of(api.get(me, "/api/applications", Application[].class).getBody());
    }
}
