package com.internshipradar.ingest.ashby;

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
 * One company's public Ashby job board.
 *
 * Endpoint (public, no login): GET https://api.ashbyhq.com/posting-api/job-board/{board}
 * Docs: https://developers.ashbyhq.com/docs/public-job-posting-api (checked Dec 2026). The response is
 * {"jobs": [...]}, each with "id", "title", "location", "secondaryLocations" [{"location"}], "isRemote",
 * "isListed", "descriptionPlain", "jobUrl" and "publishedAt" (ISO time). Ashby doesn't send the
 * company's name, so it comes from companies.yml. Unlisted jobs are skipped.
 */
public class AshbySource implements PostingSource {

    static final String DEFAULT_BASE_URL = "https://api.ashbyhq.com/posting-api/job-board/";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String board;
    private final String company;
    private final PoliteHttpClient http;
    private final String baseUrl;

    public AshbySource(String board, String company, PoliteHttpClient http) {
        this(board, company, http, DEFAULT_BASE_URL);
    }

    /** baseUrl is only changed in tests, to point at a local fake server. */
    AshbySource(String board, String company, PoliteHttpClient http, String baseUrl) {
        this.board = board;
        this.company = company;
        this.http = http;
        this.baseUrl = baseUrl;
    }

    @Override
    public String id() {
        return "ashby:" + board;
    }

    @Override
    public String displayName() {
        return "Ashby: " + board;
    }

    @Override
    public List<RawPosting> fetch() throws SourceException {
        String body = http.get(baseUrl + board);
        JsonNode root;
        try {
            root = JSON.readTree(body);
        } catch (JsonProcessingException e) {
            throw new SourceException("Ashby response is not valid JSON", body, e);
        }
        JsonNode jobs = root.path("jobs");
        if (!jobs.isArray()) {
            throw new SourceException("Ashby response has no \"jobs\" array; the format may have changed", body);
        }

        List<RawPosting> postings = new ArrayList<>();
        for (JsonNode job : jobs) {
            String id = job.path("id").asText("").strip();
            String title = job.path("title").asText("").strip();
            if (id.isEmpty() || title.isEmpty() || !job.path("isListed").asBoolean(true)) {
                continue;
            }
            postings.add(new RawPosting(
                    id,
                    company,
                    title,
                    location(job),
                    job.path("descriptionPlain").asText("").strip(),
                    Text.blankToNull(job.path("jobUrl").asText("")),
                    parseTime(job.path("publishedAt").asText(""))));
        }
        return postings;
    }

    /** Main and secondary places, separated by "; " for LocationMatcher, plus "Remote" for remote jobs. */
    private static String location(JsonNode job) {
        List<String> places = new ArrayList<>();
        Text.addPlace(places, job.path("location").asText(""));
        for (JsonNode place : job.path("secondaryLocations")) {
            Text.addPlace(places, place.path("location").asText(""));
        }
        if (job.path("isRemote").asBoolean(false)) {
            Text.addPlace(places, "Remote");
        }
        return places.isEmpty() ? null : String.join("; ", places);
    }

    private static Instant parseTime(String s) {
        if (s.isBlank()) {
            return null;
        }
        try {
            return OffsetDateTime.parse(s).toInstant();
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
