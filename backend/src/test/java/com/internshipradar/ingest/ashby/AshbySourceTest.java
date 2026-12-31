package com.internshipradar.ingest.ashby;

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

/** Runs AshbySource against a local HTTP server serving a small saved response. */
class AshbySourceTest {

    HttpServer server;
    String baseUrl;
    AtomicReference<String> seenPath = new AtomicReference<>();
    volatile int status = 200;
    volatile String body;

    @BeforeEach
    void startServer() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/ashby/jobs.json")) {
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

    AshbySource source() {
        return new AshbySource("acme", "Acme Corp", new PoliteHttpClient("TestAgent/1.0", Duration.ZERO), baseUrl);
    }

    @Test
    void readsListedJobsWithAllTheirPlaces() throws SourceException {
        List<RawPosting> postings = source().fetch();

        assertThat(seenPath.get()).isEqualTo("/acme");
        assertThat(postings).extracting(RawPosting::title).containsExactly("Research Intern", "Data Engineer");

        RawPosting intern = postings.get(0);
        assertThat(intern.externalId()).isEqualTo("1111-aaaa");
        assertThat(intern.company()).isEqualTo("Acme Corp");
        assertThat(intern.location()).isEqualTo("San Francisco; Seattle"); // the repeat is dropped
        assertThat(intern.descriptionText()).isEqualTo("Train models in Python.");
        assertThat(intern.url()).isEqualTo("https://jobs.ashbyhq.com/acme/1111-aaaa");
        assertThat(intern.postedAt()).isEqualTo(Instant.parse("2026-12-19T06:47:34.720Z"));
    }

    @Test
    void remoteJobsSayRemoteAndBadFieldsBecomeNull() throws SourceException {
        RawPosting remote = source().fetch().get(1);
        assertThat(remote.location()).isEqualTo("Remote");
        assertThat(remote.url()).isNull();
        assertThat(remote.postedAt()).isNull();
    }

    @Test
    void theIdNamesTheBoard() {
        assertThat(source().id()).isEqualTo("ashby:acme");
    }

    @Test
    void aChangedFormatOrHttpErrorFailsWithTheRawResponse() {
        body = "[]";
        assertThatThrownBy(() -> source().fetch())
                .isInstanceOf(SourceException.class)
                .hasMessageContaining("no \"jobs\" array");

        status = 404;
        body = "Not Found";
        assertThatThrownBy(() -> source().fetch()).isInstanceOf(SourceException.class).hasMessageContaining("404");
    }
}
