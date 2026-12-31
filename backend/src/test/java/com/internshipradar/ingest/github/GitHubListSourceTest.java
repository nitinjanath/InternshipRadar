package com.internshipradar.ingest.github;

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

/** Runs GitHubListSource against a local HTTP server serving a small saved listings.json. */
class GitHubListSourceTest {

    HttpServer server;
    String baseUrl;
    AtomicReference<String> seenPath = new AtomicReference<>();
    volatile int status = 200;
    volatile String body;

    @BeforeEach
    void startServer() throws IOException {
        try (InputStream in = getClass().getResourceAsStream("/github/listings.json")) {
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

    GitHubListSource source() {
        return new GitHubListSource("someone/Summer2027-Internships",
                new PoliteHttpClient("TestAgent/1.0", Duration.ZERO), baseUrl);
    }

    @Test
    void readsActiveVisibleRowsFromTheListingsFile() throws SourceException {
        List<RawPosting> postings = source().fetch();

        assertThat(seenPath.get()).isEqualTo("/someone/Summer2027-Internships/HEAD/.github/scripts/listings.json");
        assertThat(postings).extracting(RawPosting::title).containsExactly(
                "Embedded Software Engineering Intern", "Software Engineer Intern", "Quant Research Intern");

        RawPosting swe = postings.get(1);
        assertThat(swe.externalId()).isEqualTo("11111111-2222-3333-4444-555555555555");
        assertThat(swe.company()).isEqualTo("Acme Robotics");
        assertThat(swe.location()).isEqualTo("New York, NY; San Francisco, CA");
        assertThat(swe.url()).isEqualTo("https://example.com/apply/swe");
        assertThat(swe.postedAt()).isEqualTo(Instant.ofEpochSecond(1798540000));
        assertThat(swe.descriptionText()).contains("Season: Summer").contains("Does Not Offer Sponsorship");
    }

    @Test
    void missingFieldsBecomeNull() throws SourceException {
        RawPosting quant = source().fetch().get(2);
        assertThat(quant.location()).isNull();
        assertThat(quant.url()).isNull();
        assertThat(quant.postedAt()).isNull();
        assertThat(quant.descriptionText()).doesNotContain("Sponsorship"); // "Other" says nothing useful
    }

    @Test
    void theIdNamesTheRepo() {
        assertThat(source().id()).isEqualTo("github:someone/Summer2027-Internships");
    }

    @Test
    void aChangedFormatOrHttpErrorFailsWithTheRawResponse() {
        body = "{\"listings\": []}";
        assertThatThrownBy(() -> source().fetch())
                .isInstanceOf(SourceException.class)
                .hasMessageContaining("not a JSON array")
                .satisfies(e -> assertThat(((SourceException) e).rawResponse()).contains("listings"));

        status = 404;
        body = "404: Not Found";
        assertThatThrownBy(() -> source().fetch()).isInstanceOf(SourceException.class).hasMessageContaining("404");
    }

    @Test
    void readsTheSimplifyListFormatWithTermsAndCategory() throws SourceException {
        body = """
                [{"id": "s-1", "company_name": "Acme", "title": "ML Intern", "locations": ["Remote in USA"],
                  "url": "https://example.com/ml", "date_posted": 1798540000, "active": true, "is_visible": true,
                  "terms": ["Summer 2027", "N/A", "Fall 2027"], "category": "Data Science, AI & Machine Learning",
                  "sponsorship": "Offers Sponsorship"}]
                """;
        RawPosting ml = source().fetch().get(0);
        assertThat(ml.descriptionText())
                .contains("Season: Summer 2027, Fall 2027.")
                .contains("Category: Data Science, AI & Machine Learning.")
                .contains("Sponsorship: Offers Sponsorship.")
                .doesNotContain("N/A");
    }
}
