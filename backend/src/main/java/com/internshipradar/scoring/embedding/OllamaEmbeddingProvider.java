package com.internshipradar.scoring.embedding;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internshipradar.config.RadarProperties;
import org.springframework.stereotype.Component;

/**
 * Embeddings from a local Ollama server (POST /api/embed), called with Java's built-in HTTP client.
 * Free and private: texts never leave the machine. Switched on with EMBEDDING_PROVIDER=ollama.
 */
@Component
public class OllamaEmbeddingProvider implements EmbeddingProvider {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final boolean enabled;
    private final String baseUrl;
    private final String model;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    public OllamaEmbeddingProvider(RadarProperties props) {
        this.enabled = "ollama".equalsIgnoreCase(props.embedding().provider());
        this.baseUrl = props.embedding().ollamaUrl().replaceAll("/+$", "");
        this.model = props.embedding().model();
    }

    @Override
    public boolean enabled() {
        return enabled;
    }

    @Override
    public String model() {
        return model;
    }

    @Override
    public List<float[]> embed(List<String> texts) {
        try {
            String body = JSON.writeValueAsString(Map.of("model", model, "input", texts));
            HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl + "/api/embed"))
                    .timeout(Duration.ofMinutes(2)) // the first call also loads the model
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                // Ollama's error text names the problem, e.g. a model that hasn't been pulled. It never contains our texts.
                throw new EmbeddingException("Ollama answered HTTP " + response.statusCode() + ": "
                        + JSON.readTree(response.body()).path("error").asText(""), null);
            }
            return readEmbeddings(response.body(), texts.size());
        } catch (java.net.http.HttpTimeoutException e) {
            throw new EmbeddingException("Ollama took longer than 2 minutes to answer", e);
        } catch (IOException e) {
            throw new EmbeddingException("Can't reach Ollama at " + baseUrl + " (is `ollama serve` running?)", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new EmbeddingException("Interrupted while waiting for Ollama", e);
        }
    }

    static List<float[]> readEmbeddings(String body, int expected) throws IOException {
        JsonNode list = JSON.readTree(body).path("embeddings");
        if (!list.isArray() || list.size() != expected) {
            throw new EmbeddingException("Ollama returned " + list.size() + " embeddings for " + expected + " texts", null);
        }
        List<float[]> result = new ArrayList<>(expected);
        for (JsonNode vector : list) {
            float[] values = new float[vector.size()];
            for (int i = 0; i < values.length; i++) {
                values[i] = (float) vector.get(i).asDouble();
            }
            result.add(values);
        }
        return result;
    }
}
