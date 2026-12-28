package com.internshipradar.auth;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.Locale;

import com.internshipradar.config.RadarProperties;
import com.internshipradar.web.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/**
 * POST /api/auth/register, POST /api/auth/login, POST /api/auth/logout, GET /api/auth/me.
 * Register and login both answer with a session cookie. Nothing here logs emails, passwords or tokens.
 */
@RestController
public class AuthController {

    public record Credentials(
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72) String password) {
    }

    public record Me(long id, String email) {
    }

    private final UserStore users;
    private final SessionStore sessions;
    private final PasswordEncoder encoder;
    private final Clock clock;
    private final boolean secureCookie;
    /** Hash of a throwaway password, compared against when the email doesn't exist (see login). */
    private final String dummyHash;

    public AuthController(UserStore users, SessionStore sessions, PasswordEncoder encoder, Clock clock,
                          RadarProperties props) {
        this.users = users;
        this.sessions = sessions;
        this.encoder = encoder;
        this.clock = clock;
        this.secureCookie = props.cookieSecure();
        this.dummyHash = encoder.encode("not-a-real-password");
    }

    @PostMapping("/api/auth/register")
    public ResponseEntity<Me> register(@Valid @RequestBody Credentials body) {
        // bcrypt only looks at the first 72 bytes; refuse longer so two different passwords can't collide.
        if (body.password().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Password is too long (72 bytes at most)");
        }
        String email = normalize(body.email());
        long id = users.create(email, encoder.encode(body.password()), clock.instant())
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "An account with this email already exists"));
        return withSession(HttpStatus.CREATED, id, email);
    }

    @PostMapping("/api/auth/login")
    public ResponseEntity<Me> login(@Valid @RequestBody Credentials body) {
        var user = users.findByEmail(normalize(body.email()));
        // Always run bcrypt, even for an unknown email, so response time doesn't reveal which emails exist.
        boolean ok = encoder.matches(body.password(), user.map(UserStore.UserRow::passwordHash).orElse(dummyHash));
        if (user.isEmpty() || !ok) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Wrong email or password");
        }
        return withSession(HttpStatus.OK, user.get().id(), user.get().email());
    }

    @PostMapping("/api/auth/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        String token = SessionCookie.read(request);
        if (token != null) {
            sessions.delete(token);
        }
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, SessionCookie.clear(secureCookie))
                .build();
    }

    @GetMapping("/api/auth/me")
    public Me me(@AuthenticationPrincipal CurrentUser user) {
        return new Me(user.id(), user.email());
    }

    private ResponseEntity<Me> withSession(HttpStatus status, long userId, String email) {
        String token = sessions.create(userId);
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, SessionCookie.create(token, secureCookie))
                .body(new Me(userId, email));
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
