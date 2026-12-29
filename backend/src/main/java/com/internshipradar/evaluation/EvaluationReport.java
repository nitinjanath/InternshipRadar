package com.internshipradar.evaluation;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.sql.DataSource;

import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * Reads labels and stored scores from the database, evaluates every scorer version for each user who
 * has labels, prints a table and writes a CSV (R16). Only postings that are still open and visible
 * count: a closed posting has no current score, which isn't the scorer's fault.
 * The CSV identifies users by id, not email, so it can be shared.
 */
public final class EvaluationReport {

    static final int RECOMMENDED_LABELS = 100;

    private final JdbcClient jdbc;

    public EvaluationReport(DataSource dataSource) {
        this.jdbc = JdbcClient.create(dataSource);
    }

    private record User(long id, String email) {
    }

    /** Runs the evaluation. email limits it to one user (null = everyone with labels). Returns the number of users evaluated. */
    public int run(String email, Path csv, PrintStream out, Instant now) throws IOException {
        List<User> users = jdbc.sql("""
                SELECT u.id, u.email FROM users u
                WHERE EXISTS (SELECT 1 FROM labels l WHERE l.user_id = u.id)
                  AND (CAST(:email AS TEXT) IS NULL OR u.email = lower(CAST(:email AS TEXT)))
                ORDER BY u.id
                """)
                .param("email", email)
                .query((rs, n) -> new User(rs.getLong("id"), rs.getString("email")))
                .list();
        if (users.isEmpty()) {
            out.println(email == null ? "Nobody has labeled any postings yet. Label some with Good fit / Bad fit on the Postings page."
                    : "No labels found for " + email + ".");
            return 0;
        }
        List<String> csvLines = new ArrayList<>();
        csvLines.add("evaluated_at,user_id,scorer_version,labeled,good,precision_at_10,good_in_top_20,"
                + "good_in_top_20_share,random_baseline");
        for (User user : users) {
            Map<Long, Boolean> labels = new LinkedHashMap<>();
            jdbc.sql("""
                    SELECT l.posting_id, l.label = 'good' AS good
                    FROM labels l JOIN visible_postings p ON p.id = l.posting_id
                    WHERE l.user_id = :user ORDER BY l.posting_id
                    """)
                    .param("user", user.id())
                    .query((rs, n) -> labels.put(rs.getLong("posting_id"), rs.getBoolean("good")))
                    .list();
            List<String> versions = jdbc.sql("SELECT DISTINCT scorer_version FROM matches WHERE user_id = :user ORDER BY 1")
                    .param("user", user.id()).query(String.class).list();

            List<Evaluation.Result> results = new ArrayList<>();
            for (String version : versions) {
                Map<Long, Integer> scores = new LinkedHashMap<>();
                jdbc.sql("SELECT posting_id, score FROM matches WHERE user_id = :user AND scorer_version = :version")
                        .param("user", user.id()).param("version", version)
                        .query((rs, n) -> scores.put(rs.getLong("posting_id"), rs.getInt("score")))
                        .list();
                results.add(Evaluation.evaluate(version, labels, scores));
            }
            print(out, user, labels, results);
            for (Evaluation.Result r : results) {
                csvLines.add(String.join(",", now.toString(), String.valueOf(user.id()), r.scorerVersion(),
                        String.valueOf(r.labeled()), String.valueOf(r.good()), num(r.precisionAt10()),
                        num(r.goodInTop20()), r.goodInTop20Share() == null ? "" : num(r.goodInTop20Share()),
                        num(r.randomBaseline())));
            }
        }
        if (csv.getParent() != null) {
            Files.createDirectories(csv.getParent());
        }
        Files.write(csv, csvLines);
        out.println("Saved to " + csv);
        return users.size();
    }

    private static void print(PrintStream out, User user, Map<Long, Boolean> labels, List<Evaluation.Result> results) {
        long good = labels.values().stream().filter(Boolean::booleanValue).count();
        out.println();
        out.printf("%s: %d labeled postings still open (%d good fit, %d bad fit)%n",
                user.email(), labels.size(), good, labels.size() - good);
        if (labels.size() < RECOMMENDED_LABELS) {
            out.printf("Only %d labels; label at least %d before trusting a comparison.%n", labels.size(), RECOMMENDED_LABELS);
        }
        if (results.isEmpty()) {
            out.println("No scores stored for this user yet (save a profile first).");
            return;
        }
        out.println();
        out.printf("| %-14s | %-14s | %-22s | %-15s |%n", "Scorer", "Precision@10", "Good fits in top 20", "Random baseline");
        out.printf("|%s|%s|%s|%s|%n", "-".repeat(16), "-".repeat(16), "-".repeat(24), "-".repeat(17));
        for (Evaluation.Result r : results) {
            String recall = r.goodInTop20Share() == null ? "n/a (no good fits)"
                    : String.format(Locale.ROOT, "%s of %d (%.0f%%)", trim(r.goodInTop20()), r.good(), 100 * r.goodInTop20Share());
            out.printf(Locale.ROOT, "| %-14s | %-14.2f | %-22s | %-15.2f |%n",
                    r.scorerVersion(), r.precisionAt10(), recall, r.randomBaseline());
        }
    }

    /** 3.0 -> "3", 2.5 -> "2.5". */
    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.format(Locale.ROOT, "%.1f", value);
    }

    private static String num(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }
}
