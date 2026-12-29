package com.internshipradar.scoring;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internshipradar.ingest.Db;
import com.internshipradar.profile.Profile;
import com.internshipradar.profile.ProfileStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Scores every visible posting for a user with every scorer and stores the results in matches (R9).
 * Runs when a user saves their profile and after every fetch run. Postings excluded by hard filters
 * get no match row, so they don't appear in that user's list (R10).
 */
@Service
public class MatchService {

    private static final Logger log = LoggerFactory.getLogger(MatchService.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcClient jdbc;
    private final JdbcTemplate jdbcTemplate;
    private final ProfileStore profiles;
    private final List<Scorer> scorers;
    private final Clock clock;

    public MatchService(JdbcClient jdbc, JdbcTemplate jdbcTemplate, ProfileStore profiles, List<Scorer> scorers,
                        Clock clock) {
        this.jdbc = jdbc;
        this.jdbcTemplate = jdbcTemplate;
        this.profiles = profiles;
        this.scorers = scorers;
        this.clock = clock;
    }

    @Transactional
    public void rescoreUser(long userId) {
        var profile = profiles.find(userId);
        if (profile.isEmpty()) {
            jdbc.sql("DELETE FROM matches WHERE user_id = :user").param("user", userId).update();
            return;
        }
        rescore(userId, profile.get(), loadVisiblePostings());
    }

    @Transactional
    public void rescoreAll() {
        Map<Long, Profile> all = profiles.findAll();
        if (all.isEmpty()) {
            return;
        }
        long start = System.nanoTime();
        List<Posting> postings = loadVisiblePostings();
        all.forEach((userId, profile) -> rescore(userId, profile, postings));
        log.info("Re-scored {} postings for {} users in {} ms", postings.size(), all.size(),
                (System.nanoTime() - start) / 1_000_000);
    }

    /**
     * Score one posting for every user, e.g. right after it was added by hand, without re-scoring
     * everything else. If the posting isn't visible (closed or a duplicate), its matches are just removed.
     */
    @Transactional
    public void rescorePosting(long postingId) {
        jdbc.sql("DELETE FROM matches WHERE posting_id = :posting").param("posting", postingId).update();
        List<Posting> posting = loadVisiblePostings(postingId);
        if (posting.isEmpty()) {
            return;
        }
        Instant now = clock.instant();
        List<Object[]> rows = new ArrayList<>();
        profiles.findAll().forEach((userId, profile) -> {
            for (Scorer scorer : scorers) {
                ScoreResult result = scorer.score(profile, posting.get(0));
                if (!result.excluded()) {
                    rows.add(new Object[] {userId, postingId, scorer.version(), result.score(),
                            toJson(result.reasons()), Db.ts(now)});
                }
            }
        });
        insertMatches(rows);
    }

    private void rescore(long userId, Profile profile, List<Posting> postings) {
        Instant now = clock.instant();
        for (Scorer scorer : scorers) {
            List<Object[]> rows = new ArrayList<>();
            for (Posting posting : postings) {
                ScoreResult result = scorer.score(profile, posting);
                if (!result.excluded()) {
                    rows.add(new Object[] {userId, posting.id(), scorer.version(), result.score(),
                            toJson(result.reasons()), Db.ts(now)});
                }
            }
            // Replace this user's results for this scorer in one go; the transaction means the list
            // never shows a half-finished state.
            jdbc.sql("DELETE FROM matches WHERE user_id = :user AND scorer_version = :version")
                    .param("user", userId).param("version", scorer.version())
                    .update();
            insertMatches(rows);
        }
    }

    private void insertMatches(List<Object[]> rows) {
        jdbcTemplate.batchUpdate("""
                INSERT INTO matches (user_id, posting_id, scorer_version, score, reasons, created_at)
                VALUES (?, ?, ?, ?, CAST(? AS jsonb), ?)
                """, rows);
    }

    private List<Posting> loadVisiblePostings() {
        return loadVisiblePostings(null);
    }

    /** All visible postings, or just the one with this id (if it is visible). */
    private List<Posting> loadVisiblePostings(Long onlyId) {
        return jdbc.sql("""
                SELECT p.id, c.name AS company, p.title, p.location, p.description_text
                FROM visible_postings p JOIN companies c ON c.id = p.company_id
                WHERE CAST(:onlyId AS BIGINT) IS NULL OR p.id = :onlyId
                ORDER BY p.id
                """)
                .param("onlyId", onlyId)
                .query((rs, n) -> new Posting(rs.getLong("id"), rs.getString("company"), rs.getString("title"),
                        rs.getString("location"), rs.getString("description_text")))
                .list();
    }

    private static String toJson(List<String> reasons) {
        try {
            return JSON.writeValueAsString(reasons);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
