package com.internshipradar.ingest.lever;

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
import com.internshipradar.ingest.Text;

/**
 * One company's public Lever job board.
 *
 * Endpoint (public, no login): GET https://api.lever.co/v0/postings/{site}?mode=json
 * Docs: https://github.com/lever/postings-api (checked Dec 2026). The response is a JSON array of
 * postings with "id", "text" (the title), "categories" {"location", "allLocations", "commitment"},
 * "descriptionPlain", "lists" [{"text", "content" (HTML)}], "additionalPlain", "hostedUrl",
 * "createdAt" (epoch milliseconds) and "workplaceType". Lever doesn't send the company's name, so it
 * comes from companies.yml.
 */
public class LeverSource implements PostingSource {

    static final String DEFAULT_BASE_URL = "https://api.lever.co/v0/postings/";

    private static final ObjectMapper JSON = new ObjectMapper();

    private final String site;
    private final String company;
    private final PoliteHttpClient http;
    private final String baseUrl;

    public LeverSource(String site, String company, PoliteHttpClient http) {
        this(site, company, http, DEFAULT_BASE_URL);
    }

    /** baseUrl is only changed in tests, to point at a local fake server. */
    LeverSource(String site, String company, PoliteHttpClient http, String baseUrl) {
        this.site = site;
        this.company = company;
        this.http = http;
        this.baseUrl = baseUrl;
    }

    @Override
    public String id() {
        return "lever:" + site;
    }

    @Override
    public String displayName() {
        return "Lever: " + site;
    }

    @Override
    public List<RawPosting> fetch() throws SourceException {
        String body = http.get(baseUrl + site + "?mode=json");
        JsonNode jobs;
        try {
            jobs = JSON.readTree(body);
        } catch (JsonProcessingException e) {
            throw new SourceException("Lever response is not valid JSON", body, e);
        }
        if (!jobs.isArray()) {
            throw new SourceException("Lever response is not a JSON array; the format may have changed", body);
        }

        List<RawPosting> postings = new ArrayList<>();
        for (JsonNode job : jobs) {
            String id = job.path("id").asText("").strip();
            String title = job.path("text").asText("").strip();
            if (id.isEmpty() || title.isEmpty()) {
                continue;
            }
            long createdMillis = job.path("createdAt").asLong(0);
            postings.add(new RawPosting(
                    id,
                    company,
                    title,
                    location(job),
                    description(job),
                    Text.blankToNull(job.path("hostedUrl").asText("")),
                    createdMillis > 0 ? Instant.ofEpochMilli(createdMillis) : null));
        }
        return postings;
    }

    /** Every listed place, separated by "; " for LocationMatcher, plus "Remote" for remote jobs. */
    private static String location(JsonNode job) {
        List<String> places = new ArrayList<>();
        for (JsonNode place : job.path("categories").path("allLocations")) {
            Text.addPlace(places, place.asText(""));
        }
        if (places.isEmpty()) {
            Text.addPlace(places, job.path("categories").path("location").asText(""));
        }
        if ("remote".equalsIgnoreCase(job.path("workplaceType").asText(""))) {
            Text.addPlace(places, "Remote");
        }
        return places.isEmpty() ? null : String.join("; ", places);
    }

    /** Lever splits a description into an intro, titled lists (HTML) and a closing part; join them. */
    private static String description(JsonNode job) {
        StringBuilder b = new StringBuilder(job.path("descriptionPlain").asText("").strip());
        for (JsonNode list : job.path("lists")) {
            b.append("\n\n").append(list.path("text").asText("").strip())
                    .append('\n').append(Text.htmlToText(list.path("content").asText("")));
        }
        b.append("\n\n").append(job.path("additionalPlain").asText("").strip());
        return b.toString().strip();
    }
}
