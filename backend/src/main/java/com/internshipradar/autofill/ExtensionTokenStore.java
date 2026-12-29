package com.internshipradar.autofill;

import static com.internshipradar.ingest.Db.ts;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

import com.internshipradar.auth.CurrentUser;
import com.internshipradar.auth.SessionStore;
import com.internshipradar.ingest.Db;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The token the Chrome extension sends as "Authorization: Bearer ...". The login cookie can't be used: it is
 * SameSite=Strict, so the browser never sends it from a job site. Each user has at most one token; making a new
 * one replaces the old one, and only its hash is stored. It only opens the /api/autofill/extension/ endpoints.
 */
@Repository
public class ExtensionTokenStore {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcClient jdbc;
    private final Clock clock;

    public ExtensionTokenStore(JdbcClient jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Replace the user's token with a new one and return it. The raw token is shown to the user once. */
    public String create(long userId) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = "irx_" + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        revoke(userId);
        jdbc.sql("INSERT INTO extension_tokens (token_hash, user_id, created_at) VALUES (:hash, :user, :now)")
                .param("hash", SessionStore.hash(token)).param("user", userId).param("now", ts(clock.instant()))
                .update();
        return token;
    }

    public void revoke(long userId) {
        jdbc.sql("DELETE FROM extension_tokens WHERE user_id = :user").param("user", userId).update();
    }

    public Optional<CurrentUser> findUser(String token) {
        Optional<CurrentUser> user = jdbc.sql("""
                SELECT u.id, u.email FROM extension_tokens t JOIN users u ON u.id = t.user_id
                WHERE t.token_hash = :hash
                """)
                .param("hash", SessionStore.hash(token))
                .query((rs, n) -> new CurrentUser(rs.getLong("id"), rs.getString("email")))
                .optional();
        user.ifPresent(u -> jdbc.sql("UPDATE extension_tokens SET last_used_at = :now WHERE user_id = :user")
                .param("now", ts(clock.instant())).param("user", u.id()).update());
        return user;
    }

    /** When the token was made and last used, for the settings page; empty if the user has none. */
    public Optional<Instant[]> status(long userId) {
        return jdbc.sql("SELECT created_at, last_used_at FROM extension_tokens WHERE user_id = :user")
                .param("user", userId)
                .query((rs, n) -> new Instant[] {Db.instant(rs, "created_at"), Db.instant(rs, "last_used_at")})
                .optional();
    }
}
