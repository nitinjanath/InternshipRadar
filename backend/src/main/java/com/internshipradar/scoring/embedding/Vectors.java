package com.internshipradar.scoring.embedding;

/** Small maths helpers for embeddings. */
final class Vectors {

    private Vectors() {
    }

    /**
     * Cosine similarity: how closely two embeddings point the same way, from -1 to 1. Texts about the
     * same things score high; length doesn't matter. Returns 0 if either vector is empty or all zeros.
     */
    static double cosine(float[] a, float[] b) {
        if (a.length == 0 || a.length != b.length) {
            return 0;
        }
        double dot = 0, normA = 0, normB = 0;
        for (int i = 0; i < a.length; i++) {
            dot += a[i] * b[i];
            normA += a[i] * a[i];
            normB += b[i] * b[i];
        }
        return normA == 0 || normB == 0 ? 0 : dot / (Math.sqrt(normA) * Math.sqrt(normB));
    }
}
