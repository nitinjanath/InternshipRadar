package com.internshipradar.evaluation;

import static com.internshipradar.ingest.FakeSource.posting;
import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import javax.sql.DataSource;

import com.internshipradar.DatabaseCleaner;
import com.internshipradar.IntegrationTest;
import com.internshipradar.TestApi;
import com.internshipradar.ingest.FakeSource;
import com.internshipradar.ingest.IngestService;
import com.internshipradar.ingest.RawPosting;
import com.internshipradar.profile.Profile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/** R16 acceptance: the evaluation prints precision at 10 for each scorer version on a seeded labeled set. */
@IntegrationTest
class EvaluationReportTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcClient jdbc;
    @Autowired IngestService ingest;
    @Autowired DataSource dataSource;

    @Test
    void printsATablePerScorerAndWritesTheCsv(@TempDir Path dir) throws Exception {
        DatabaseCleaner.clean(jdbc);
        List<RawPosting> postings = new ArrayList<>();
        for (int i = 1; i <= 20; i++) {
            postings.add(posting(String.valueOf(i), "Company " + i, "Intern " + i));
        }
        ingest.run(new FakeSource("fake:a", postings), true);
        TestApi.Session ada = new TestApi(http).register("ada@example.com");
        new TestApi(http).saveProfile(ada, Profile.empty());
        long user = jdbc.sql("SELECT id FROM users").query(Long.class).single();

        // Seeded labels: "Intern 1".."Intern 5" are good fits, 6..20 bad.
        // keyword-v1 ranks posting i at score 100 - i (good ones first): precision@10 = 5/10.
        // embedding-v2 ranks them backwards (good ones last): precision@10 = 0.
        jdbc.sql("DELETE FROM matches").update();
        for (int i = 1; i <= 20; i++) {
            long posting = jdbc.sql("SELECT id FROM postings WHERE title = :t").param("t", "Intern " + i).query(Long.class).single();
            jdbc.sql("INSERT INTO labels (user_id, posting_id, label, created_at) VALUES (:u, :p, :l, now())")
                    .param("u", user).param("p", posting).param("l", i <= 5 ? "good" : "bad").update();
            for (var version : List.of(new Object[] {"keyword-v1", 100 - i}, new Object[] {"embedding-v2", i})) {
                jdbc.sql("INSERT INTO matches (user_id, posting_id, scorer_version, score, reasons, created_at) "
                                + "VALUES (:u, :p, :v, :s, '[]'::jsonb, now())")
                        .param("u", user).param("p", posting).param("v", version[0]).param("s", version[1]).update();
            }
        }

        var bytes = new ByteArrayOutputStream();
        Path csv = dir.resolve("results.csv");
        int users = new EvaluationReport(dataSource).run(null, csv, new PrintStream(bytes, true, StandardCharsets.UTF_8),
                Instant.parse("2027-01-05T12:00:00Z"));
        String printed = bytes.toString(StandardCharsets.UTF_8);
        System.out.println(printed);

        assertThat(users).isEqualTo(1);
        assertThat(printed)
                .contains("ada@example.com: 20 labeled postings still open (5 good fit, 15 bad fit)")
                .contains("Only 20 labels; label at least 100")
                .containsPattern("\\| keyword-v1 +\\| 0\\.50 +\\| 5 of 5 \\(100%\\) +\\| 0\\.25 ")
                .containsPattern("\\| embedding-v2 +\\| 0\\.00 +\\| 5 of 5 \\(100%\\) +\\| 0\\.25 ");
        List<String> lines = Files.readAllLines(csv);
        assertThat(lines).hasSize(3);
        assertThat(lines.get(0)).startsWith("evaluated_at,user_id,scorer_version,labeled,good,precision_at_10");
        assertThat(lines).anySatisfy(l -> assertThat(l).isEqualTo(
                "2027-01-05T12:00:00Z," + user + ",keyword-v1,20,5,0.5000,5.0000,1.0000,0.2500"));
        assertThat(String.join("\n", lines)).doesNotContain("ada@example.com"); // the CSV has ids, not emails
    }

    @Test
    void saysSoWhenNothingIsLabeled(@TempDir Path dir) throws Exception {
        DatabaseCleaner.clean(jdbc);
        var bytes = new ByteArrayOutputStream();
        int users = new EvaluationReport(dataSource).run(null, dir.resolve("r.csv"),
                new PrintStream(bytes, true, StandardCharsets.UTF_8), Instant.now());
        assertThat(users).isZero();
        assertThat(bytes.toString(StandardCharsets.UTF_8)).contains("Nobody has labeled any postings yet");
    }
}
