package com.internshipradar.classify;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Re-applies the classifier and dedupe rules to every stored posting when the app starts.
 * So when the rules in InternshipClassifier or DedupeKey improve, old postings are fixed too,
 * not just ones fetched afterwards. It only writes rows whose result actually changed.
 */
@Component
public class PostingRecomputer {

    private static final Logger log = LoggerFactory.getLogger(PostingRecomputer.class);

    private record Row(long id, String company, String title, String location, String description,
                       String dedupeKey, boolean isInternship) {
    }

    private final JdbcClient jdbc;

    public PostingRecomputer(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        int changed = recomputeAll();
        log.info("Recomputed internship flags and dedupe keys: {} postings changed", changed);
    }

    /** Returns how many postings changed. */
    @Transactional
    public int recomputeAll() {
        int[] changed = {0};
        jdbc.sql("""
                SELECT p.id, c.name AS company, p.title, p.location, p.description_text, p.dedupe_key, p.is_internship
                FROM postings p JOIN companies c ON c.id = p.company_id
                """)
                .query((rs, n) -> new Row(rs.getLong("id"), rs.getString("company"), rs.getString("title"),
                        rs.getString("location"), rs.getString("description_text"), rs.getString("dedupe_key"),
                        rs.getBoolean("is_internship")))
                .list()
                .forEach(row -> {
                    String key = DedupeKey.of(row.company(), row.title(), row.location());
                    boolean internship = InternshipClassifier.isInternship(row.title(), row.description());
                    if (!key.equals(row.dedupeKey()) || internship != row.isInternship()) {
                        jdbc.sql("UPDATE postings SET dedupe_key = :key, is_internship = :internship WHERE id = :id")
                                .param("key", key).param("internship", internship).param("id", row.id())
                                .update();
                        changed[0]++;
                    }
                });
        return changed[0];
    }
}
