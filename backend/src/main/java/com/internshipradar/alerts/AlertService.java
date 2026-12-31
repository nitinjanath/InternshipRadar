package com.internshipradar.alerts;

import static com.internshipradar.ingest.Db.ts;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.internshipradar.config.RadarProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Emails each user about new postings scoring at or above their threshold (R14).
 *
 * For each user it works in two steps:
 * 1. Claim: in one short transaction, lock the user's profile row, see how many alerts they already got
 *    today, and insert an alerts row (status 'pending') for each of the best new matches that fit under
 *    the daily cap. The lock makes two runs at the same moment take turns, so they can't both see
 *    "3 left today" and send 3 each; the UNIQUE (user, posting, channel) constraint means a posting can
 *    never be claimed twice, even across days.
 * 2. Send: one email listing everything claimed, then mark those rows 'sent' (or 'failed').
 *
 * Claiming before sending means a crash or a mail error can lose an alert but never repeat one, which is
 * the trade-off R14 asks for ("never send the same alert twice").
 */
@Service
public class AlertService {

    public static final String EMAIL = "email";

    private static final Logger log = LoggerFactory.getLogger(AlertService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final AlertMailer mailer;
    private final Clock clock;
    private final String scorerVersion;
    private final String appUrl;
    private final Duration newWithin;

    public AlertService(JdbcClient jdbc, TransactionTemplate tx, AlertMailer mailer, Clock clock,
                        RadarProperties props) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.mailer = mailer;
        this.clock = clock;
        this.scorerVersion = props.scoring().activeVersion();
        this.appUrl = props.alerts().appUrl();
        this.newWithin = props.alerts().newWithin();
    }

    /** Alert every user who has alerts switched on. Returns how many postings were alerted in total. */
    public int runAll() {
        List<Long> userIds = jdbc.sql("SELECT user_id FROM profiles WHERE daily_alert_cap > 0 ORDER BY user_id")
                .query(Long.class)
                .list();
        int total = 0;
        for (long userId : userIds) {
            try {
                total += runForUser(userId);
            } catch (RuntimeException e) {
                log.error("Alert run failed for user {}", userId, e);
            }
        }
        return total;
    }

    /** Claim and send this user's alerts. Returns how many postings were in the email (0 if none was sent). */
    public int runForUser(long userId) {
        List<AlertEmail.Item> claimed = tx.execute(status -> claim(userId));
        if (claimed == null || claimed.isEmpty()) {
            return 0;
        }
        String email = jdbc.sql("SELECT email FROM users WHERE id = :user").param("user", userId)
                .query(String.class).single();
        List<Long> postingIds = claimed.stream().map(AlertEmail.Item::postingId).toList();
        try {
            mailer.send(email, AlertEmail.subject(claimed), AlertEmail.body(claimed, appUrl));
            markAs(userId, postingIds, "sent", clock.instant());
            log.info("Sent an alert email with {} postings to user {}", claimed.size(), userId);
            return claimed.size();
        } catch (RuntimeException e) {
            markAs(userId, postingIds, "failed", null);
            log.warn("Alert email for user {} failed; its {} postings won't be retried: {}", userId, claimed.size(),
                    e.getMessage());
            return 0;
        }
    }

    /** Step 1. Runs inside a transaction; returns the postings this run is now responsible for sending. */
    private List<AlertEmail.Item> claim(long userId) {
        // FOR UPDATE locks this profile row until the transaction ends: a second run for the same user
        // waits here, and then sees the alerts this run claimed.
        var settings = jdbc.sql("""
                SELECT alert_threshold, daily_alert_cap FROM profiles WHERE user_id = :user FOR UPDATE
                """)
                .param("user", userId)
                .query((rs, n) -> new int[] {rs.getInt("alert_threshold"), rs.getInt("daily_alert_cap")})
                .optional();
        if (settings.isEmpty()) {
            return List.of();
        }
        int threshold = settings.get()[0];
        int cap = settings.get()[1];

        Instant now = clock.instant();
        Instant startOfDay = now.atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant();
        int usedToday = jdbc.sql("""
                SELECT count(*) FROM alerts
                WHERE user_id = :user AND channel = :channel AND created_at >= :startOfDay AND status <> 'failed'
                """)
                .param("user", userId).param("channel", EMAIL).param("startOfDay", ts(startOfDay))
                .query(Integer.class).single();
        int room = cap - usedToday;
        if (room <= 0) {
            return List.of();
        }

        // Best new matches this user hasn't been alerted about yet.
        List<AlertEmail.Item> candidates = jdbc.sql("""
                SELECT p.id, c.name AS company, p.title, p.location, p.url, m.score, m.reasons
                FROM visible_postings p
                JOIN matches m ON m.posting_id = p.id AND m.user_id = :user AND m.scorer_version = :version
                JOIN companies c ON c.id = p.company_id
                WHERE p.is_internship
                  AND m.score >= :threshold
                  AND p.first_seen_at >= :newSince
                  -- A newly added source lists jobs posted long ago; they are new to us, not to the world.
                  AND COALESCE(p.posted_at, p.first_seen_at) >= :newSince
                  AND NOT EXISTS (SELECT 1 FROM applications ap WHERE ap.user_id = :user AND ap.posting_id = p.id)
                  AND NOT EXISTS (SELECT 1 FROM alerts a
                                  WHERE a.user_id = :user AND a.posting_id = p.id AND a.channel = :channel)
                ORDER BY m.score DESC, p.first_seen_at DESC, p.id
                LIMIT :room
                """)
                .param("user", userId).param("version", scorerVersion).param("threshold", threshold)
                .param("newSince", ts(now.minus(newWithin))).param("channel", EMAIL).param("room", room)
                .query((rs, n) -> new AlertEmail.Item(rs.getLong("id"), rs.getString("company"), rs.getString("title"),
                        rs.getString("location"), rs.getString("url"), rs.getInt("score"),
                        parseReasons(rs.getString("reasons"))))
                .list();

        List<AlertEmail.Item> claimed = new ArrayList<>();
        for (AlertEmail.Item item : candidates) {
            // ON CONFLICT DO NOTHING: if this posting was claimed already, insert nothing and skip it.
            int inserted = jdbc.sql("""
                    INSERT INTO alerts (user_id, posting_id, channel, status, created_at)
                    VALUES (:user, :posting, :channel, 'pending', :now)
                    ON CONFLICT (user_id, posting_id, channel) DO NOTHING
                    """)
                    .param("user", userId).param("posting", item.postingId()).param("channel", EMAIL)
                    .param("now", ts(now))
                    .update();
            if (inserted == 1) {
                claimed.add(item);
            }
        }
        return claimed;
    }

    /** Step 2 result. sentAt is null for failures. */
    private void markAs(long userId, List<Long> postingIds, String status, Instant sentAt) {
        jdbc.sql("""
                UPDATE alerts SET status = :status, sent_at = :sentAt
                WHERE user_id = :user AND channel = :channel AND posting_id IN (:postings)
                """)
                .param("status", status).param("sentAt", ts(sentAt)).param("user", userId)
                .param("channel", EMAIL).param("postings", postingIds)
                .update();
    }

    private static List<String> parseReasons(String json) {
        try {
            return json == null ? List.of() : JSON.readValue(json, STRING_LIST);
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
