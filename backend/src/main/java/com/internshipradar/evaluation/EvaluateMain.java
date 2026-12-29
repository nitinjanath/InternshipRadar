package com.internshipradar.evaluation;

import java.nio.file.Path;
import java.time.Instant;

import org.springframework.jdbc.datasource.DriverManagerDataSource;

/**
 * Command-line entry for scripts/evaluate. Connects with the same DATABASE_* settings as the app and
 * prints the evaluation table. Usage: scripts/evaluate [--email you@example.com] [--csv results.csv]
 */
public final class EvaluateMain {

    private EvaluateMain() {
    }

    public static void main(String[] args) throws Exception {
        String email = null;
        Path csv = Path.of("evaluation-results.csv");
        for (int i = 0; i < args.length; i++) {
            switch (args[i]) {
                case "--email" -> email = args[++i];
                case "--csv" -> csv = Path.of(args[++i]);
                default -> {
                    System.err.println("Unknown option " + args[i] + ". Usage: scripts/evaluate [--email you@example.com] [--csv file.csv]");
                    System.exit(2);
                }
            }
        }
        var dataSource = new DriverManagerDataSource(
                env("DATABASE_URL", "jdbc:postgresql://localhost:5433/radar"),
                env("DATABASE_USER", "radar"),
                env("DATABASE_PASSWORD", "radar"));
        new EvaluationReport(dataSource).run(email, csv.toAbsolutePath(), System.out, Instant.now());
    }

    private static String env(String name, String fallback) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? fallback : value;
    }
}
