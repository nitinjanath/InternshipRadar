package com.internshipradar.scoring;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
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
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Scores every visible posting for a user with every scorer and stores the results in matches (R9).
 * Each scorer is prepared first, outside the transaction; one that can't run (embedding-v2 while Ollama
 * is off) is skipped and keeps its earlier results, so the other scorers are never held up.
 * Runs when a user saves their profile and after every fetch run. Postings excluded by hard filters
 * get no match row, so they don't appear in that user's list (R10).
 */
@Service
public class MatchService {

    private static final Logger log = LoggerFactory.getLogger(MatchService.class);
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcClient jdbc;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate tx;
    private final ProfileStore profiles;
    private final List<Scorer> scorers;
    private final Clock clock;

    public MatchService(JdbcClient jdbc, JdbcTemplate jdbcTemplate, TransactionTemplate tx, ProfileStore profiles,
                        List<Scorer> scorers, Clock clock) {
        this.jdbc = jdbc;
        this.jdbcTemplate = jdbcTemplate;
        this.tx = tx;
        this.profiles = profiles;
        this.scorers = scorers;
        this.clock = clock;
    }

    public void rescoreUser(long userId) {
        var profile = profiles.find(userId);
        if (profile.isEmpty()) {
            jdbc.sql("DELETE FROM matches WHERE user_id = :user").param("user", userId).update();
            return;
        }
        List<Posting> postings = loadVisiblePostings();
        List<Scorer> ready = prepared(postings, List.of(profile.get()));
        tx.executeWithoutResult(status -> {
            lockMatches();
            rescore(userId, profile.get(), postings, ready);
        });
    }

    public void rescoreAll() {
        Map<Long, Profile> all = profiles.findAll();
        if (all.isEmpty()) {
            return;
        }
        long start = System.nanoTime();
        List<Posting> postings = loadVisiblePostings();
        List<Scorer> ready = prepared(postings, all.values());
        tx.executeWithoutResult(status -> {
            lockMatches();
            all.forEach((userId, profile) -> rescore(userId, profile, postings, ready));
        });
        log.info("Re-scored {} postings for {} users with {} in {} ms", postings.size(), all.size(),
                ready.stream().map(Scorer::version).toList(), (System.nanoTime() - start) / 1_000_000);
    }

    /**
     * Score one posting for every user, e.g. right after it was added by hand, without re-scoring
     * everything else. If the posting isn't visible (closed or a duplicate), its matches are just removed.
     */
    public void rescorePosting(long postingId) {
        List<Posting> posting = loadVisiblePostings(postingId);
        Map<Long, Profile> all = profiles.findAll();
        List<Scorer> ready = posting.isEmpty() ? List.of() : prepared(posting, all.values());
        tx.executeWithoutResult(status -> {
            lockMatches();
            // Remove old rows only for scorers that will write new ones, so a paused scorer keeps its result.
            for (Scorer scorer : posting.isEmpty() ? scorers : ready) {
                jdbc.sql("DELETE FROM matches WHERE posting_id = :posting AND scorer_version = :version")
                        .param("posting", postingId).param("version", scorer.version()).update();
            }
            if (posting.isEmpty()) {
                return;
            }
            Instant now = clock.instant();
            List<Object[]> rows = new ArrayList<>();
            all.forEach((userId, profile) -> {
                for (Scorer scorer : ready) {
                    ScoreResult result = scorer.score(profile, posting.get(0));
                    if (!result.excluded()) {
                        rows.add(new Object[] {userId, postingId, scorer.version(), result.score(),
                                toJson(result.reasons()), Db.ts(now)});
                    }
                }
            });
            insertMatches(rows);
        });
    }

    /**
     * Re-scores replace rows (delete, then insert), so two running at once (startup and the first fetch,
     * or a profile save during a fetch) would collide. This Postgres lock, held until the transaction ends,
     * makes their writes take turns. Scoring itself is quick; the slow preparation happens before the lock.
     */
    private void lockMatches() {
        jdbc.sql("SELECT pg_advisory_xact_lock(hashtext('internship-radar:matches'))").query().singleRow();
    }

    /** The scorers that can run now. Slow preparation (like computing embeddings) happens here, outside the transaction. */
    private List<Scorer> prepared(List<Posting> postings, Collection<Profile> forProfiles) {
        return scorers.stream().filter(scorer -> scorer.prepare(postings, forProfiles)).toList();
    }

    private void rescore(long userId, Profile profile, List<Posting> postings, List<Scorer> ready) {
        // Profiles were read before the slow scorer preparation, so the account may have been deleted since.
        // FOR KEY SHARE also stops it being deleted until this transaction ends, so the inserts can't fail.
        boolean stillThere = jdbc.sql("SELECT 1 FROM users WHERE id = :user FOR KEY SHARE")
                .param("user", userId).query().listOfRows().size() == 1;
        if (!stillThere) {
            return;
        }
        Instant now = clock.instant();
        for (Scorer scorer : ready) {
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
                SELECT p.id, c.name AS company, p.title, p.location, p.description_text, p.is_internship
                FROM visible_postings p JOIN companies c ON c.id = p.company_id
                WHERE CAST(:onlyId AS BIGINT) IS NULL OR p.id = :onlyId
                ORDER BY p.id
                """)
                .param("onlyId", onlyId)
                .query((rs, n) -> new Posting(rs.getLong("id"), rs.getString("company"), rs.getString("title"),
                        rs.getString("location"), rs.getString("description_text"), rs.getBoolean("is_internship")))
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
