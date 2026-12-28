package com.internshipradar.ingest.greenhouse;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internshipradar.ingest.PoliteHttpClient;
import com.internshipradar.ingest.PostingSource;
import com.internshipradar.ingest.RawPosting;
import com.internshipradar.ingest.SourceException;
import com.internshipradar.ingest.Text;

/**
 * One company's public Greenhouse job board.
 *
 * Endpoint (public, no login): GET https://boards-api.greenhouse.io/v1/boards/{token}/jobs?content=true
 * Docs: https://developers.greenhouse.io/job-board.html (checked Dec 2026). The response is
 * {"jobs": [...], "meta": {"total": n}}; "content" is the description as entity-escaped HTML.
 */
public class GreenhouseSource implements PostingSource {

    static final String DEFAULT_BASE_URL = "https://boards-api.greenhouse.io/v1/boards/";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String boardToken;
    private final String baseUrl;
    private final PoliteHttpClient http;

    public GreenhouseSource(String boardToken, PoliteHttpClient http) {
        this(boardToken, http, DEFAULT_BASE_URL);
    }

    /** baseUrl is only changed in tests, to point at a local fake server. */
    GreenhouseSource(String boardToken, PoliteHttpClient http, String baseUrl) {
        this.boardToken = boardToken;
        this.http = http;
        this.baseUrl = baseUrl;
    }

    @Override
    public String id() {
        return "greenhouse:" + boardToken;
    }

    @Override
    public String displayName() {
        return "Greenhouse: " + boardToken;
    }

    @Override
    public List<RawPosting> fetch() throws SourceException {
        String body = http.get(baseUrl + boardToken + "/jobs?content=true");
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (JsonProcessingException e) {
            throw new SourceException("Greenhouse response is not valid JSON", body, e);
        }
        JsonNode jobs = root.path("jobs");
        if (!jobs.isArray()) {
            throw new SourceException("Greenhouse response has no \"jobs\" array; the format may have changed", body);
        }

        List<RawPosting> postings = new ArrayList<>();
        for (JsonNode job : jobs) {
            String id = job.path("id").asText("");
            String title = job.path("title").asText("").strip();
            if (id.isEmpty() || title.isEmpty()) {
                continue; // nothing useful to store
            }
            postings.add(new RawPosting(
                    id,
                    textOr(job.path("company_name"), boardToken),
                    title,
                    textOr(job.path("location").path("name"), null),
                    Text.htmlToText(job.path("content").asText("")),
                    textOr(job.path("absolute_url"), null),
                    parseTime(job.path("first_published").asText(null))));
        }
        return postings;
    }

    private static String textOr(JsonNode node, String fallback) {
        String s = node.asText("").strip();
        return s.isEmpty() ? fallback : s;
    }

    private static Instant parseTime(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(s).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
