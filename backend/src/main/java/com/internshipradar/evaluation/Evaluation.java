package com.internshipradar.evaluation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Ranking-quality numbers for one scorer on one user's labels (R16). Pure maths, no database.
 *
 * The labeled postings are put in the order the scorer ranks them, best first; postings the scorer
 * excluded with a hard filter go last. Then:
 *   precision@10       share of the first 10 that you labeled good fit
 *   good in top 20     how many of all your good-fit postings are among the first 20
 *   random baseline    share of good among all labeled: what a random order would score on average
 *
 * Postings with equal scores have no real order, so when a group of ties crosses the cut-off at 10 or
 * 20, each tied posting counts for its fair share of the remaining places (the average over every
 * order of the ties), rather than letting the posting id decide.
 */
public final class Evaluation {

    public static final int PRECISION_AT = 10;
    public static final int RECALL_AT = 20;

    /** goodInTop20 can be a fraction because of ties; goodInTop20Share is null when nothing is labeled good. */
    public record Result(String scorerVersion, int labeled, int good, double precisionAt10, double goodInTop20,
                         Double goodInTop20Share, double randomBaseline) {
    }

    private Evaluation() {
    }

    /**
     * @param labels posting id -> true for good fit, false for bad fit
     * @param scores posting id -> score, for the postings this scorer kept (others were excluded)
     */
    public static Result evaluate(String scorerVersion, Map<Long, Boolean> labels, Map<Long, Integer> scores) {
        int labeled = labels.size();
        int good = (int) labels.values().stream().filter(Boolean::booleanValue).count();
        if (labeled == 0) {
            return new Result(scorerVersion, 0, 0, 0, 0, null, 0);
        }
        // Group labeled postings by score, best first; excluded ones form the last group (score -1).
        List<int[]> groups = new ArrayList<>(); // each: {score, size, goodCount}
        labels.entrySet().stream()
                .map(e -> new int[] {scores.getOrDefault(e.getKey(), -1), e.getValue() ? 1 : 0})
                .sorted(Comparator.comparingInt((int[] a) -> a[0]).reversed())
                .forEach(item -> {
                    int[] last = groups.isEmpty() ? null : groups.get(groups.size() - 1);
                    if (last != null && last[0] == item[0]) {
                        last[1]++;
                        last[2] += item[1];
                    } else {
                        groups.add(new int[] {item[0], 1, item[1]});
                    }
                });
        int precisionDepth = Math.min(PRECISION_AT, labeled);
        double precision = expectedGoodInTop(groups, precisionDepth) / precisionDepth;
        double goodInTop20 = expectedGoodInTop(groups, RECALL_AT);
        return new Result(scorerVersion, labeled, good, precision, goodInTop20,
                good == 0 ? null : goodInTop20 / good, (double) good / labeled);
    }

    /** Expected number of good postings among the first k, with ties at the cut-off shared fairly. */
    static double expectedGoodInTop(List<int[]> groups, int k) {
        double total = 0;
        int placesLeft = k;
        for (int[] group : groups) {
            if (placesLeft <= 0) {
                break;
            }
            int size = group[1];
            int goodCount = group[2];
            if (size <= placesLeft) {
                total += goodCount;
                placesLeft -= size;
            } else {
                total += goodCount * (double) placesLeft / size;
                placesLeft = 0;
            }
        }
        return total;
    }
}
