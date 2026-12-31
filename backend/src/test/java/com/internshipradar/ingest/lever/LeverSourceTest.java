package com.internshipradar.ingest.lever;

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

/** Runs LeverSource against a local HTTP server serving a small saved response. */
class LeverSourceTest {

    HttpServer server;
    String baseUrl;
    AtomicReference<String> seenPath = new AtomicReference<>();
    volatile int status = 200;
    volatile String body;

    @BeforeEach
    void startServer() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/lever/postings.json")) {
            body = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            seenPath.set(exchange.getRequestURI().toString());
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    LeverSource source() {
        return new LeverSource("acme", "Acme Corp", new PoliteHttpClient("TestAgent/1.0", Duration.ZERO), baseUrl);
    }

    @Test
    void readsPostingsWithTheirListsAndPlaces() throws SourceException {
        List<RawPosting> postings = source().fetch();

        assertThat(seenPath.get()).isEqualTo("/acme?mode=json");
        assertThat(postings).extracting(RawPosting::title)
                .containsExactly("Software Engineer Intern", "Forward Deployed Engineer");

        RawPosting intern = postings.get(0);
        assertThat(intern.externalId()).isEqualTo("aaaa-1111");
        assertThat(intern.company()).isEqualTo("Acme Corp");
        assertThat(intern.location()).isEqualTo("New York, NY; Denver, CO");
        assertThat(intern.url()).isEqualTo("https://jobs.lever.co/acme/aaaa-1111");
        assertThat(intern.postedAt()).isEqualTo(Instant.ofEpochMilli(1798540000123L));
        assertThat(intern.descriptionText())
                .contains("Build data tools", "What you'll do", "• Write Java & TypeScript", "We sponsor visas.")
                .doesNotContain("<li>");
    }

    @Test
    void remoteJobsSayRemoteAndMissingFieldsBecomeNull() throws SourceException {
        RawPosting remote = source().fetch().get(1);
        assertThat(remote.location()).isEqualTo("United States; Remote");
        assertThat(remote.url()).isNull();
        assertThat(remote.postedAt()).isNull();
        assertThat(remote.descriptionText()).isEmpty();
    }

    @Test
    void theIdNamesTheBoard() {
        assertThat(source().id()).isEqualTo("lever:acme");
    }

    @Test
    void aChangedFormatOrHttpErrorFailsWithTheRawResponse() {
        body = "{\"postings\": []}";
        assertThatThrownBy(() -> source().fetch())
                .isInstanceOf(SourceException.class)
                .hasMessageContaining("not a JSON array")
                .satisfies(e -> assertThat(((SourceException) e).rawResponse()).contains("postings"));

        status = 404;
        body = "{\"ok\":false,\"error\":\"Document not found\"}";
        assertThatThrownBy(() -> source().fetch()).isInstanceOf(SourceException.class).hasMessageContaining("404");
    }
}
