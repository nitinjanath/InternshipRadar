package com.internshipradar.ingest;

import static com.internshipradar.ingest.Db.ts;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Saves fetched postings. Saving the same posting again updates it instead of duplicating it (R2). */
@Repository
public class PostingStore {

    private final JdbcClient jdbc;

    public PostingStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Insert new postings and refresh known ones, all in one transaction. */
    @Transactional
    public IngestCounts upsertAll(String sourceId, List<RawPosting> postings, Instant now) {
        Map<String, Long> companyIds = new HashMap<>();
        int inserted = 0;
        for (RawPosting p : postings) {
            long companyId = companyIds.computeIfAbsent(Text.normalizeCompany(p.company()),
                    normalized -> companyId(p.company(), normalized));
            if (upsert(sourceId, companyId, p, now)) {
                inserted++;
            }
        }
        return new IngestCounts(postings.size(), inserted, postings.size() - inserted);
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

    /** Returns true if the posting was new. */
    private boolean upsert(String sourceId, long companyId, RawPosting p, Instant now) {
        // The UNIQUE (source_id, external_id) constraint is what makes ingest idempotent:
        // a second insert of the same posting turns into an update of the existing row.
        // "xmax = 0" is a PostgreSQL detail: it is true only for a freshly inserted row.
        return jdbc.sql("""
                INSERT INTO postings (source_id, external_id, company_id, title, location, description_text,
                                      url, posted_at, first_seen_at, last_seen_at)
                VALUES (:source, :externalId, :company, :title, :location, :description,
                        :url, :postedAt, :now, :now)
                ON CONFLICT (source_id, external_id) DO UPDATE SET
                    company_id       = EXCLUDED.company_id,
                    title            = EXCLUDED.title,
                    location         = EXCLUDED.location,
                    description_text = EXCLUDED.description_text,
                    url              = EXCLUDED.url,
                    posted_at        = EXCLUDED.posted_at,
                    last_seen_at     = EXCLUDED.last_seen_at
                RETURNING (xmax = 0) AS inserted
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
                .query(Boolean.class)
                .single();
    }
}
