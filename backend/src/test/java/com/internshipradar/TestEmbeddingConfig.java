package com.internshipradar;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.internshipradar.scoring.embedding.EmbeddingProvider;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Replaces Ollama in integration tests. Off by default so other tests see only keyword-v1; embedding
 * tests switch it on. Its "embedding" counts words into 64 buckets, so texts sharing words are similar:
 * crude, but deterministic and enough to test the plumbing.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestEmbeddingConfig {

    @Bean
    @Primary
    FakeEmbeddings fakeEmbeddings() {
        return new FakeEmbeddings();
    }

    public static class FakeEmbeddings implements EmbeddingProvider {
        public volatile boolean enabled = false;
        public volatile boolean failing = false;
        public final List<String> embedded = new ArrayList<>();

        @Override
        public boolean enabled() {
            return enabled;
        }

        @Override
        public String model() {
            return "fake-words";
        }

        @Override
        public synchronized List<float[]> embed(List<String> texts) {
            if (failing) {
                throw new EmbeddingException("fake provider is down", null);
            }
            embedded.addAll(texts);
            List<float[]> result = new ArrayList<>();
            for (String text : texts) {
                float[] v = new float[64];
                for (String word : text.toLowerCase(Locale.ROOT).replaceAll("^search_(query|document): ", "").split("\\W+")) {
                    if (word.length() > 2) {
                        v[Math.floorMod(word.hashCode(), 64)] += 1;
                    }
                }
                result.add(v);
            }
            return result;
        }

        public synchronized void reset() {
            enabled = false;
            failing = false;
            embedded.clear();
        }
    }
}
