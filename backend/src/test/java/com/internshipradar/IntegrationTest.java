package com.internshipradar;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Put this on a test class to start the whole app against a real PostgreSQL (Testcontainers),
 * with a controllable clock and without the scheduler, so tests decide when fetches happen.
 * Every integration test uses the same settings, so Spring starts the app only once per test run.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "radar.fetch.scheduler-enabled=false",
                "radar.companies-file=src/test/resources/companies-none.yml"
        })
@Import({TestcontainersConfig.class, TestClockConfig.class, TestMailConfig.class, TestAiConfig.class,
        TestEmbeddingConfig.class})
public @interface IntegrationTest {
}
