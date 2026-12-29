package com.internshipradar.scoring.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import com.internshipradar.config.RadarProperties;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The Ollama client against a fake HTTP server: request shape, parsing, errors. */
class OllamaEmbeddingProviderTest {

    HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    OllamaEmbeddingProvider provider(String providerName, int status, String reply, AtomicReference<String> seen) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/embed", exchange -> {
            seen.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = reply.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/";
        return new OllamaEmbeddingProvider(new RadarProperties(null, null, null, Duration.ZERO, false, null, null, null,
                new RadarProperties.Embedding(providerName, url, "nomic-embed-text")));
    }

    @Test
    void sendsTheTextsAndReadsOneEmbeddingEach() throws Exception {
        var seen = new AtomicReference<String>();
        var ollama = provider("ollama", 200, "{\"model\":\"nomic-embed-text\",\"embeddings\":[[0.5,-1],[0.25,2]]}", seen);

        List<float[]> vectors = ollama.embed(List.of("first", "second"));

        assertThat(ollama.enabled()).isTrue();
        assertThat(seen.get()).contains("\"model\":\"nomic-embed-text\"").contains("\"input\":[\"first\",\"second\"]");
        assertThat(vectors).hasSize(2);
        assertThat(vectors.get(0)).containsExactly(0.5f, -1f);
        assertThat(vectors.get(1)).containsExactly(0.25f, 2f);
    }

    @Test
    void reportsErrorsInPlainWords() throws Exception {
        var ollama = provider("ollama", 404, "{\"error\":\"model \\\"nomic-embed-text\\\" not found, try pulling it first\"}",
                new AtomicReference<>());
        assertThatThrownBy(() -> ollama.embed(List.of("x")))
                .isInstanceOf(EmbeddingProvider.EmbeddingException.class)
                .hasMessageContaining("HTTP 404").hasMessageContaining("try pulling it first");

        var wrongCount = provider("ollama", 200, "{\"embeddings\":[[1]]}", new AtomicReference<>());
        assertThatThrownBy(() -> wrongCount.embed(List.of("a", "b"))).hasMessageContaining("1 embeddings for 2 texts");
    }

    @Test
    void offUnlessConfiguredAndClearWhenUnreachable() throws Exception {
        assertThat(provider("none", 200, "{}", new AtomicReference<>()).enabled()).isFalse();
        server.stop(0);
        var unreachable = new OllamaEmbeddingProvider(new RadarProperties(null, null, null, Duration.ZERO, false, null,
                null, null, new RadarProperties.Embedding("ollama", "http://127.0.0.1:1", "m")));
        assertThatThrownBy(() -> unreachable.embed(List.of("x"))).hasMessageContaining("is `ollama serve` running?");
    }

    @Test
    void cosineSimilarity() {
        assertThat(Vectors.cosine(new float[] {1, 0}, new float[] {2, 0})).isEqualTo(1.0);
        assertThat(Vectors.cosine(new float[] {1, 0}, new float[] {0, 3})).isEqualTo(0.0);
        assertThat(Vectors.cosine(new float[] {1, 0}, new float[] {-1, 0})).isEqualTo(-1.0);
        assertThat(Vectors.cosine(new float[] {0, 0}, new float[] {1, 1})).isEqualTo(0.0);
        assertThat(Vectors.cosine(new float[] {1}, new float[] {1, 1})).isEqualTo(0.0);
    }
}
