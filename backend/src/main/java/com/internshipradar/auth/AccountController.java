package com.internshipradar.auth;

import com.internshipradar.autofill.DraftQuota;
import com.internshipradar.config.RadarProperties;
import com.internshipradar.profile.ProfileStore;
import com.internshipradar.scoring.embedding.EmbeddingScorerV2;
import com.internshipradar.web.ApiException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * DELETE /api/account (R18): deletes the logged-in user and all their data.
 *
 * The password is asked again, so a session left open on a shared computer can't wipe the account.
 * Deleting the users row removes every user-owned row through ON DELETE CASCADE (profile, sessions,
 * matches, applications, alerts, labels, autofill details and token). What the app keeps in memory
 * for the user (their AI-draft count, their resume's embedding) is dropped too. Postings are shared
 * and not personal, so a posting the user added by hand stays for everyone else.
 */
@RestController
public class AccountController {

    public record DeleteRequest(@NotBlank String password) {
    }

    private final JdbcClient jdbc;
    private final UserStore users;
    private final ProfileStore profiles;
    private final PasswordEncoder encoder;
    private final DraftQuota draftQuota;
    private final EmbeddingScorerV2 embeddingScorer;
    private final boolean secureCookie;

    public AccountController(JdbcClient jdbc, UserStore users, ProfileStore profiles, PasswordEncoder encoder,
                             DraftQuota draftQuota, EmbeddingScorerV2 embeddingScorer, RadarProperties props) {
        this.jdbc = jdbc;
        this.users = users;
        this.profiles = profiles;
        this.encoder = encoder;
        this.draftQuota = draftQuota;
        this.embeddingScorer = embeddingScorer;
        this.secureCookie = props.cookieSecure();
    }

    @DeleteMapping("/api/account")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal CurrentUser user, @Valid @RequestBody DeleteRequest body) {
        var row = users.findByEmail(user.email())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Account not found"));
        if (!encoder.matches(body.password(), row.passwordHash())) {
            // 403, not 401: the user is still logged in, the confirmation was just wrong.
            throw new ApiException(HttpStatus.FORBIDDEN, "Wrong password; your account was not deleted");
        }
        profiles.find(user.id()).ifPresent(embeddingScorer::forget);
        jdbc.sql("DELETE FROM users WHERE id = :id").param("id", user.id()).update();
        draftQuota.forget(user.id());
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, SessionCookie.clear(secureCookie))
                .build();
    }
}
