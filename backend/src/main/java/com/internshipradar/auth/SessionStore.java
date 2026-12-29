package com.internshipradar.auth;

import static com.internshipradar.ingest.Db.ts;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Login sessions. A session is a random token given to the browser in a cookie.
 * The database only keeps the token's SHA-256 hash, so reading the database doesn't let anyone log in.
 */
@Repository
public class SessionStore {

    public static final Duration LIFETIME = Duration.ofDays(30);

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final Clock clock;

    public SessionStore(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Creates a session and returns the raw token. This is the only time the raw token exists on the server. */
    public String create(long userId) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = clock.instant();
        jdbc.sql("DELETE FROM sessions WHERE expires_at < :now").param("now", ts(now)).update();
        jdbc.sql("""
                INSERT INTO sessions (token_hash, user_id, created_at, expires_at)
                VALUES (:hash, :user, :now, :expires)
                """)
                .param("hash", hash(token)).param("user", userId)
                .param("now", ts(now)).param("expires", ts(now.plus(LIFETIME)))
                .update();
        return token;
    }

    public Optional<CurrentUser> findUser(String token) {
        return jdbc.sql("""
                SELECT u.id, u.email FROM sessions s JOIN users u ON u.id = s.user_id
                WHERE s.token_hash = :hash AND s.expires_at > :now
                """)
                .param("hash", hash(token)).param("now", ts(clock.instant()))
                .query((rs, n) -> new CurrentUser(rs.getLong("id"), rs.getString("email")))
                .optional();
    }

    public void delete(String token) {
        jdbc.sql("DELETE FROM sessions WHERE token_hash = :hash").param("hash", hash(token)).update();
    }

    public static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available in Java", e);
        }
    }
}
