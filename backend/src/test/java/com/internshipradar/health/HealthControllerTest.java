package com.internshipradar.health;

import static org.assertj.core.api.Assertions.assertThat;

import com.internshipradar.TestcontainersConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfig.class)
class HealthControllerTest {

    @Autowired
    TestRestTemplate http;

    @Test
    void healthReportsOkWhenDatabaseIsReachableAndMigrated() {
        ResponseEntity<HealthController.HealthResponse> response =
                http.getForEntity("/api/health", HealthController.HealthResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().status()).isEqualTo("ok");
        assertThat(response.getBody().databaseUp()).isTrue();
        // Flyway ran V1, so the sources table exists (and is empty in Slice 0).
        assertThat(response.getBody().sources()).isEmpty();
    }
}
