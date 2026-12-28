package com.internshipradar.postings;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestClockConfig.MutableClock;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class PostingControllerTest {

    @Autowired TestRestTemplate http;
    @Autowired IngestService ingest;
    @Autowired JdbcClient jdbc;
    @Autowired MutableClock clock;

    @BeforeEach
    void setUp() {
        DatabaseCleaner.clean(jdbc);
        clock.set(Instant.parse("2027-01-15T12:00:00Z"));
    }

    @Test
    void listsNewestPostingsFirstWithPaging() {
        ingest.run(new FakeSource("fake:a", List.of(posting("1", "Acme", "Older Intern"))), true);
        clock.advance(Duration.ofHours(1));
        ingest.run(new FakeSource("fake:b", List.of(posting("2", "Globex", "Newer Intern"))), true);

        PostingController.Page page = http.getForObject("/api/postings?page=0&size=1", PostingController.Page.class);

        assertThat(page.total()).isEqualTo(2);
        assertThat(page.items()).hasSize(1);
        assertThat(page.items().get(0).title()).isEqualTo("Newer Intern");
        assertThat(page.items().get(0).company()).isEqualTo("Globex");
        assertThat(page.items().get(0).source()).isEqualTo("fake:b");

        PostingController.Page second = http.getForObject("/api/postings?page=1&size=1", PostingController.Page.class);
        assertThat(second.items().get(0).title()).isEqualTo("Older Intern");
    }

    @Test
    void rejectsAPageSizeThatIsTooLarge() {
        assertThat(http.getForEntity("/api/postings?size=5000", String.class).getStatusCode())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
