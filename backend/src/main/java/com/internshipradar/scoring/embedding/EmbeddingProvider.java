package com.internshipradar.scoring.embedding;

import java.util.List;

/**
 * Turns texts into embeddings: lists of numbers where texts with similar meaning get similar numbers.
 * Behind an interface so the provider (now a local Ollama model) can be swapped without touching the scorer.
 */
public interface EmbeddingProvider {

    /** False when no provider is configured; embedding-v2 then doesn't run. */
    boolean enabled();

    /** Names the model, so stored embeddings from a different model are computed again. */
    String model();

    /** One embedding per text, in the same order. Throws EmbeddingException if the provider fails. */
    List<float[]> embed(List<String> texts);

    class EmbeddingException extends RuntimeException {
        public EmbeddingException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
