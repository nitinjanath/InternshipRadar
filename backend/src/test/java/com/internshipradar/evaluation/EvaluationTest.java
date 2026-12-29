package com.internshipradar.evaluation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** The ranking-quality maths (R16), on small hand-checked examples. */
class EvaluationTest {

    /** Postings 1..n; the first `good` ids are good fits. */
    static Map<Long, Boolean> labels(int n, int good) {
        Map<Long, Boolean> labels = new HashMap<>();
        for (long id = 1; id <= n; id++) {
            labels.put(id, id <= good);
        }
        return labels;
    }

    @Test
    void perfectAndWorstRankings() {
        Map<Long, Boolean> labels = labels(30, 10);
        Map<Long, Integer> perfect = new HashMap<>();
        Map<Long, Integer> worst = new HashMap<>();
        for (long id = 1; id <= 30; id++) {
            perfect.put(id, (int) (100 - id)); // good ones (1..10) highest
            worst.put(id, (int) id);           // good ones lowest
        }
        var best = Evaluation.evaluate("perfect", labels, perfect);
        assertThat(best.precisionAt10()).isEqualTo(1.0);
        assertThat(best.goodInTop20()).isEqualTo(10);
        assertThat(best.goodInTop20Share()).isEqualTo(1.0);
        assertThat(best.randomBaseline()).isCloseTo(1.0 / 3, within(1e-9));

        var bad = Evaluation.evaluate("worst", labels, worst);
        assertThat(bad.precisionAt10()).isEqualTo(0.0);
        assertThat(bad.goodInTop20()).isEqualTo(0);
    }

    @Test
    void excludedPostingsRankLast() {
        Map<Long, Boolean> labels = labels(12, 2);
        Map<Long, Integer> scores = new HashMap<>();
        for (long id = 3; id <= 12; id++) {
            scores.put(id, 50); // the two good ones (1, 2) were excluded: no score
        }
        var result = Evaluation.evaluate("v", labels, scores);
        assertThat(result.precisionAt10()).isEqualTo(0.0);
        assertThat(result.goodInTop20()).isEqualTo(2); // 12 postings fit in the top 20
    }

    @Test
    void tiesAtTheCutOffShareThePlacesFairly() {
        // 8 postings score 90 (4 good), then 4 postings tie at 50 (2 good): 2 of the 4 tied places fit in the top 10.
        Map<Long, Boolean> labels = new HashMap<>();
        Map<Long, Integer> scores = new HashMap<>();
        for (long id = 1; id <= 8; id++) {
            labels.put(id, id <= 4);
            scores.put(id, 90);
        }
        for (long id = 9; id <= 12; id++) {
            labels.put(id, id <= 10);
            scores.put(id, 50);
        }
        var result = Evaluation.evaluate("v", labels, scores);
        // expected good in top 10 = 4 + 2 * (2 / 4) = 5
        assertThat(result.precisionAt10()).isEqualTo(0.5);
    }

    @Test
    void smallAndEmptySamples() {
        var few = Evaluation.evaluate("v", labels(4, 1), Map.of(1L, 80, 2L, 70, 3L, 60, 4L, 50));
        assertThat(few.precisionAt10()).isEqualTo(0.25); // fewer than 10 labels: share of what there is
        var noGood = Evaluation.evaluate("v", labels(3, 0), Map.of());
        assertThat(noGood.goodInTop20Share()).isNull();
        var nothing = Evaluation.evaluate("v", Map.of(), Map.of());
        assertThat(nothing.labeled()).isZero();
    }
}
