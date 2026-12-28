package com.internshipradar.scoring;

import java.util.List;

/**
 * A scorer's verdict on one posting for one user: either excluded by a hard filter (with the reason),
 * or a score from 0 to 100 with short reasons a person can read.
 */
public record ScoreResult(boolean excluded, int score, List<String> reasons) {

    public static ScoreResult excluded(String reason) {
        return new ScoreResult(true, 0, List.of(reason));
    }

    public static ScoreResult scored(int score, List<String> reasons) {
        return new ScoreResult(false, Math.max(0, Math.min(100, score)), List.copyOf(reasons));
    }
}
