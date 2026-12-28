package com.internshipradar.health;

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
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;

@IntegrationTest
class HealthControllerTest {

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
    void healthReportsOkWhenDatabaseIsReachableAndMigrated() {
        ResponseEntity<HealthController.HealthResponse> response =
                http.getForEntity("/api/health", HealthController.HealthResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody().status()).isEqualTo("ok");
        assertThat(response.getBody().databaseUp()).isTrue();
        assertThat(response.getBody().sources()).isEmpty();
    }

    @Test
    void aSourceBecomesStaleAfterTheThresholdAndShowsItsLastError() {
        ingest.run(new FakeSource("fake:good", List.of(FakeSource.posting("1", "Acme", "Intern"))), true);
        ingest.run(FakeSource.failing("fake:broken", "HTTP 500 from example.com"), true);

        HealthController.HealthResponse now = http.getForObject("/api/health", HealthController.HealthResponse.class);
        assertThat(source(now, "fake:good").stale()).isFalse();
        assertThat(source(now, "fake:broken").stale()).isTrue(); // never succeeded
        assertThat(source(now, "fake:broken").lastError()).isEqualTo("HTTP 500 from example.com");
        assertThat(source(now, "fake:good").lastError()).isNull();

        clock.advance(Duration.ofHours(3)); // default stale-after is 2 hours
        HealthController.HealthResponse later = http.getForObject("/api/health", HealthController.HealthResponse.class);
        assertThat(source(later, "fake:good").stale()).isTrue();
    }

    private static HealthController.SourceHealth source(HealthController.HealthResponse health, String id) {
        return health.sources().stream().filter(s -> s.id().equals(id)).findFirst().orElseThrow();
    }
}
