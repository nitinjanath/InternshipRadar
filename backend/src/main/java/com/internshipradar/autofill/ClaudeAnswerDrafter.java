package com.internshipradar.autofill;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internshipradar.config.RadarProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Drafts answers with the Claude API (POST /v1/messages), called with Java's built-in HTTP client so no new
 * library is needed. The key comes from ANTHROPIC_API_KEY; without one, drafting is simply switched off.
 *
 * Request choices: model claude-opus-5-5 with effort "medium" (short writing doesn't need more thinking);
 * "fallbacks": "default" lets the API retry on another model if a safety check declines the request; a
 * "refusal" stop reason is still handled in case nothing could answer. Only text blocks are read from the
 * reply, so thinking blocks are skipped. Nothing about the resume, question or answer is ever logged (R20).
 */
@Component
public class ClaudeAnswerDrafter implements AnswerDrafter {

    static final String API_VERSION = "2026-10-21";
    static final String FALLBACK_BETA = "server-side-fallback-2026-07-01";

    private static final Logger log = LoggerFactory.getLogger(ClaudeAnswerDrafter.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private final String apiKey;
    private final String baseUrl;
    private final String model;

    public ClaudeAnswerDrafter(RadarProperties props) {
        this.apiKey = props.ai().apiKey() == null ? "" : props.ai().apiKey().strip();
        this.baseUrl = props.ai().baseUrl().replaceAll("/+$", "");
        this.model = props.ai().model();
    }

    @Override
    public boolean enabled() {
        return !apiKey.isEmpty();
    }

    @Override
    public String draft(DraftPrompt prompt) {
        if (!enabled()) {
            throw new DraftException("AI drafts are switched off: set ANTHROPIC_API_KEY and restart the app.");
        }
        String body = requestBody(prompt);
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/messages"))
                .timeout(Duration.ofSeconds(120))
                .header("content-type", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", API_VERSION)
                .header("anthropic-beta", FALLBACK_BETA)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        long start = System.nanoTime();
        HttpResponse<String> response;
        try {
            response = http.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            throw new DraftException("Couldn't reach the Claude API. Check your internet connection and try again.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DraftException("Drafting was interrupted.");
        }
        String draft = readDraft(response.statusCode(), response.body());
        log.info("Drafted an application answer in {} ms", (System.nanoTime() - start) / 1_000_000);
        return draft;
    }

    String requestBody(DraftPrompt prompt) {
        Map<String, Object> body = Map.of(
                "model", model,
                "max_tokens", 16000,
                "output_config", Map.of("effort", "medium"),
                "fallbacks", "default",
                "system", DraftPrompt.SYSTEM,
                "messages", List.of(Map.of("role", "user", "content", prompt.userMessage())));
        try {
            return JSON.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Turns the API's answer into draft text, or a DraftException the user can understand. */
    static String readDraft(int status, String responseBody) {
        JsonNode root;
        try {
            root = JSON.readTree(responseBody);
        } catch (JsonProcessingException e) {
            throw new DraftException("The Claude API sent an unexpected reply (HTTP " + status + ").");
        }
        if (status / 100 != 2) {
            String type = root.path("error").path("type").asText("");
            throw new DraftException(switch (status) {
                case 401, 403 -> "The Claude API rejected the API key. Check ANTHROPIC_API_KEY.";
                case 429 -> "The Claude API is rate-limiting requests. Try again in a minute.";
                case 529 -> "The Claude API is busy right now. Try again in a minute.";
                default -> "The Claude API returned an error (HTTP " + status + (type.isEmpty() ? "" : ", " + type) + ").";
            });
        }
        if ("refusal".equals(root.path("stop_reason").asText())) {
            throw new DraftException("Claude declined to draft this answer. Try rewording the question, or write it yourself.");
        }
        StringBuilder text = new StringBuilder();
        for (JsonNode block : root.path("content")) {
            if ("text".equals(block.path("type").asText())) {
                text.append(block.path("text").asText());
            }
        }
        String draft = text.toString().strip();
        if (draft.isEmpty()) {
            throw new DraftException("Claude returned an empty draft. Try again.");
        }
        return draft;
    }
}
