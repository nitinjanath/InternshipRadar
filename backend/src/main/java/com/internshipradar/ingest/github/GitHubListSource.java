package com.internshipradar.ingest.github;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internshipradar.ingest.PoliteHttpClient;
import com.internshipradar.ingest.PostingSource;
import com.internshipradar.ingest.RawPosting;
import com.internshipradar.ingest.SourceException;

/**
 * A community-maintained internship list on GitHub, such as vanshb03/Summer2027-Internships (MIT licence)
 * or SimplifyJobs/Summer2027-Internships.
 *
 * These repos keep their rows in .github/scripts/listings.json (the README table is generated from it),
 * so we read that file instead of parsing markdown. It is a JSON array of objects like
 * {"id", "company_name", "title", "locations": [...], "url", "date_posted": epoch seconds,
 * "active", "is_visible", "season" or "terms", "category", "sponsorship"}. Checked Dec 2026. "HEAD" in the URL means the repo's
 * default branch. Rows marked inactive or hidden are skipped, so they close after three fetches (R4).
 */
public class GitHubListSource implements PostingSource {

    static final String DEFAULT_BASE_URL = "https://raw.githubusercontent.com/";
    static final String LISTINGS_PATH = "/HEAD/.github/scripts/listings.json";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String repo;
    private final PoliteHttpClient http;
    private final String baseUrl;

    public GitHubListSource(String repo, PoliteHttpClient http) {
        this(repo, http, DEFAULT_BASE_URL);
    }

    /** baseUrl is only changed in tests, to point at a local fake server. */
    GitHubListSource(String repo, PoliteHttpClient http, String baseUrl) {
        this.repo = repo;
        this.http = http;
        this.baseUrl = baseUrl;
    }

    @Override
    public String id() {
        return "github:" + repo;
    }

    @Override
    public String displayName() {
        return "GitHub list: " + repo;
    }

    @Override
    public List<RawPosting> fetch() throws SourceException {
        String body = http.get(baseUrl + repo + LISTINGS_PATH);
        JsonNode rows;
        try {
            rows = JSON.readTree(body);
        } catch (JsonProcessingException e) {
            throw new SourceException("GitHub list is not valid JSON", body, e);
        }
        if (!rows.isArray()) {
            throw new SourceException("GitHub list is not a JSON array; the format may have changed", body);
        }

        List<RawPosting> postings = new ArrayList<>();
        for (JsonNode row : rows) {
            if (!row.path("active").asBoolean(false) || !row.path("is_visible").asBoolean(true)) {
                continue;
            }
            String id = row.path("id").asText("").strip();
            String company = row.path("company_name").asText("").strip();
            String title = row.path("title").asText("").strip();
            if (id.isEmpty() || company.isEmpty() || title.isEmpty()) {
                continue;
            }
            postings.add(new RawPosting(
                    id,
                    company,
                    title,
                    locations(row.path("locations")),
                    description(row),
                    blankToNull(row.path("url").asText("")),
                    epochSeconds(row.path("date_posted"))));
        }
        return postings;
    }

    /** "New York, NY; Remote". LocationMatcher splits on ";" and checks each place. */
    private static String locations(JsonNode node) {
        List<String> places = new ArrayList<>();
        for (JsonNode place : node) {
            String p = place.asText("").strip();
            if (!p.isEmpty()) {
                places.add(p);
            }
        }
        return places.isEmpty() ? null : String.join("; ", places);
    }

    /**
     * The list has no job description, only a few facts, so the description is built from those.
     * Scoring then works mostly from the title, which the README notes.
     */
    private String description(JsonNode row) {
        StringBuilder b = new StringBuilder("Listed on the GitHub internship list ").append(repo).append('.');
        String season = row.path("season").asText("").strip();
        if (season.isEmpty()) {
            season = joined(row.path("terms")); // Simplify's list writes ["Summer 2027", ...] instead
        }
        if (!season.isEmpty()) {
            b.append(" Season: ").append(season).append('.');
        }
        String category = row.path("category").asText("").strip();
        if (!category.isEmpty()) {
            b.append(" Category: ").append(category).append('.');
        }
        String sponsorship = row.path("sponsorship").asText("").strip();
        if (!sponsorship.isEmpty() && !sponsorship.equalsIgnoreCase("Other")) {
            b.append(" Sponsorship: ").append(sponsorship).append('.');
        }
        return b.toString();
    }

    private static String joined(JsonNode array) {
        List<String> parts = new ArrayList<>();
        for (JsonNode item : array) {
            String p = item.asText("").strip();
            if (!p.isEmpty() && !p.equalsIgnoreCase("N/A")) {
                parts.add(p);
            }
        }
        return String.join(", ", parts);
    }

    private static Instant epochSeconds(JsonNode node) {
        long seconds = node.asLong(0);
        return seconds > 0 ? Instant.ofEpochSecond(seconds) : null;
    }

    private static String blankToNull(String s) {
        return s.isBlank() ? null : s.strip();
    }
}
