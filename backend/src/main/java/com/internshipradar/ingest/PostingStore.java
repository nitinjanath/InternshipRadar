package com.internshipradar.ingest;

import static com.internshipradar.ingest.Db.ts;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.internshipradar.classify.DedupeKey;
import com.internshipradar.classify.InternshipClassifier;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Saves fetched postings. Saving the same posting again updates it instead of duplicating it (R2),
 * and postings a source stops listing are closed after a few fetches (R4).
 */
@Repository
public class PostingStore {

    /** R4: a posting missing from this many successful fetches in a row is closed. */
    public static final int MISSES_BEFORE_CLOSED = 3;

    private final JdbcClient jdbc;

    public PostingStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Record the result of one successful fetch, all in one transaction: insert new postings,
     * refresh (and reopen) known ones, and count a miss for every posting this fetch didn't list.
     * Only call this after a successful fetch; a failed fetch must not count as a miss.
     */
    @Transactional
    public IngestCounts upsertAll(String sourceId, List<RawPosting> postings, Instant now) {
        Map<String, Long> companyIds = new HashMap<>();
        int inserted = 0;
        for (RawPosting p : postings) {
            long companyId = companyIds.computeIfAbsent(Text.normalizeCompany(p.company()),
                    normalized -> companyId(p.company(), normalized));
            boolean internship = InternshipClassifier.isInternship(p.title(), p.descriptionText());
            if (upsert(sourceId, companyId, p, now, internship).inserted()) {
                inserted++;
            }
        }
        int closed = markMissing(sourceId, now);
        return new IngestCounts(postings.size(), inserted, postings.size() - inserted, closed);
    }

    /**
     * Save one posting a user added by hand. It counts as an internship whatever its title says (the user
     * added it on purpose), and it is never closed by missed fetches because the manual source never fetches.
     * Adding the same URL again updates the existing posting. Returns the posting's id.
     */
    @Transactional
    public long saveManual(String sourceId, RawPosting p, Instant now) {
        long companyId = companyId(p.company(), Text.normalizeCompany(p.company()));
        return upsert(sourceId, companyId, p, now, true).id();
    }

    /**
     * Every posting of this source that the fetch didn't touch still has an older last_seen_at.
     * Add a miss to each, and close the ones that reach the limit. Returns how many were closed now.
     * (In SET, "missed_fetches" means the value before this update, so +1 is the new count.)
     */
    private int markMissing(String sourceId, Instant now) {
        List<Boolean> closedNow = jdbc.sql("""
                UPDATE postings SET
                    missed_fetches = missed_fetches + 1,
                    closed_at = CASE
                        WHEN closed_at IS NULL AND missed_fetches + 1 >= :limit THEN :now
                        ELSE closed_at
                    END
                WHERE source_id = :source AND last_seen_at < :now
                RETURNING closed_at = :now
                """)
                .param("source", sourceId).param("now", ts(now)).param("limit", MISSES_BEFORE_CLOSED)
                .query(Boolean.class)
                .list();
        return (int) closedNow.stream().filter(Boolean.TRUE::equals).count();
    }

    private long companyId(String name, String normalizedName) {
        // "DO UPDATE" with no real change makes RETURNING give back the id of an existing row too.
        return jdbc.sql("""
                INSERT INTO companies (name, normalized_name) VALUES (:name, :normalized)
                ON CONFLICT (normalized_name) DO UPDATE SET normalized_name = EXCLUDED.normalized_name
                RETURNING id
                """)
                .param("name", name).param("normalized", normalizedName)
                .query(Long.class)
                .single();
    }

    private record Upserted(long id, boolean inserted) {
    }

    private Upserted upsert(String sourceId, long companyId, RawPosting p, Instant now, boolean isInternship) {
        // The UNIQUE (source_id, external_id) constraint is what makes ingest idempotent:
        // a second insert of the same posting turns into an update of the existing row.
        // "xmax = 0" is a PostgreSQL detail: it is true only for a freshly inserted row.
        // Seeing a posting again resets its misses and reopens it if it had been closed (R4).
        return jdbc.sql("""
                INSERT INTO postings (source_id, external_id, company_id, title, location, description_text,
                                      url, posted_at, first_seen_at, last_seen_at, dedupe_key, is_internship)
                VALUES (:source, :externalId, :company, :title, :location, :description,
                        :url, :postedAt, :now, :now, :dedupeKey, :isInternship)
                ON CONFLICT (source_id, external_id) DO UPDATE SET
                    company_id       = EXCLUDED.company_id,
                    title            = EXCLUDED.title,
                    location         = EXCLUDED.location,
                    description_text = EXCLUDED.description_text,
                    url              = EXCLUDED.url,
                    posted_at        = EXCLUDED.posted_at,
                    last_seen_at     = EXCLUDED.last_seen_at,
                    dedupe_key       = EXCLUDED.dedupe_key,
                    is_internship    = EXCLUDED.is_internship,
                    missed_fetches   = 0,
                    closed_at        = NULL
                RETURNING id, (xmax = 0) AS inserted
                """)
                .param("source", sourceId)
                .param("externalId", p.externalId())
                .param("company", companyId)
                .param("title", p.title())
                .param("location", p.location())
                .param("description", p.descriptionText())
                .param("url", p.url())
                .param("postedAt", ts(p.postedAt()))
                .param("now", ts(now))
                .param("dedupeKey", DedupeKey.of(p.company(), p.title(), p.location()))
                .param("isInternship", isInternship)
                .query((rs, n) -> new Upserted(rs.getLong("id"), rs.getBoolean("inserted")))
                .single();
    }
}
