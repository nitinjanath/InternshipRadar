package com.internshipradar.auth;

import static com.internshipradar.ingest.Db.ts;

import java.time.Instant;
import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class UserStore {

    public record UserRow(long id, String email, String passwordHash) {
    }

    private final JdbcClient jdbc;

    public UserStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Returns the new user's id, or empty if the email is already registered. */
    public Optional<Long> create(String email, String passwordHash, Instant now) {
        try {
            return Optional.of(jdbc.sql("""
                    INSERT INTO users (email, password_hash, created_at) VALUES (:email, :hash, :now)
                    RETURNING id
                    """)
                    .param("email", email).param("hash", passwordHash).param("now", ts(now))
                    .query(Long.class)
                    .single());
        } catch (DuplicateKeyException e) {
            return Optional.empty();
        }
    }

    public Optional<UserRow> findByEmail(String email) {
        return jdbc.sql("SELECT id, email, password_hash FROM users WHERE email = :email")
                .param("email", email)
                .query((rs, n) -> new UserRow(rs.getLong("id"), rs.getString("email"), rs.getString("password_hash")))
                .optional();
    }
}
