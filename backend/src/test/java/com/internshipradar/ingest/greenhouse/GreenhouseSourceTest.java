package com.internshipradar.ingest.greenhouse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.internshipradar.ingest.PoliteHttpClient;
import com.internshipradar.ingest.RawPosting;
import com.internshipradar.ingest.SourceException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Runs GreenhouseSource against a tiny local HTTP server (built into the JDK) that serves a
 * saved fixture, so the test never touches the real Greenhouse.
 */
class GreenhouseSourceTest {

    HttpServer server;
    String baseUrl;
    AtomicReference<String> seenUserAgent = new AtomicReference<>();
    AtomicReference<String> seenPath = new AtomicReference<>();
    volatile int status = 200;
    volatile String body;

    @BeforeEach
    void startServer() throws IOException {
        body = fixture("greenhouse/jobs.json");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            seenUserAgent.set(exchange.getRequestHeaders().getFirst("User-Agent"));
            seenPath.set(exchange.getRequestURI().toString());
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/v1/boards/";
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    GreenhouseSource source() {
        return new GreenhouseSource("acme", new PoliteHttpClient("TestAgent/1.0", Duration.ZERO), baseUrl);
    }

    @Test
    void parsesJobsFromTheFixture() throws Exception {
        List<RawPosting> postings = source().fetch();

        assertThat(seenPath.get()).isEqualTo("/v1/boards/acme/jobs?content=true");
        assertThat(seenUserAgent.get()).isEqualTo("TestAgent/1.0");
        assertThat(postings).hasSize(2);

        RawPosting first = postings.get(0);
        assertThat(first.externalId()).isEqualTo("4001");
        assertThat(first.company()).isEqualTo("Acme Robotics");
        assertThat(first.title()).isEqualTo("Software Engineering Intern (Summer 2027)");
        assertThat(first.location()).isEqualTo("San Francisco, CA");
        assertThat(first.url()).isEqualTo("https://boards.greenhouse.io/acme/jobs/4001");
        assertThat(first.postedAt()).isEqualTo(Instant.parse("2026-12-01T15:00:00Z"));
        assertThat(first.descriptionText()).isEqualTo("Build robots & tools.\n• Java\n• Python");

        // Missing company_name and first_published fall back sensibly.
        RawPosting second = postings.get(1);
        assertThat(second.company()).isEqualTo("acme");
        assertThat(second.postedAt()).isNull();
    }

    @Test
    void anHttpErrorBecomesASourceExceptionWithTheBody() {
        status = 404;
        body = "{\"status\":404,\"error\":\"Job board not found\"}";

        assertThatThrownBy(() -> source().fetch())
                .isInstanceOf(SourceException.class)
                .hasMessageContaining("HTTP 404")
                .satisfies(e -> assertThat(((SourceException) e).rawResponse()).contains("Job board not found"));
    }

    @Test
    void anUnexpectedFormatBecomesASourceException() {
        body = "{\"postings\": []}";

        assertThatThrownBy(() -> source().fetch())
                .isInstanceOf(SourceException.class)
                .hasMessageContaining("format may have changed");
    }

    @Test
    void sourceIdIncludesTheBoardToken() {
        assertThat(source().id()).isEqualTo("greenhouse:acme");
    }

    private static String fixture(String name) throws IOException {
        try (InputStream in = GreenhouseSourceTest.class.getClassLoader().getResourceAsStream(name)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
