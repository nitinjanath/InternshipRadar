package com.internshipradar.auth;

import java.time.Duration;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;

/**
 * The session cookie. HttpOnly: JavaScript can't read it, so a script injected into the page can't steal it.
 * SameSite=Strict: browsers don't send it with requests started by other sites, which blocks
 * cross-site request forgery. Secure (HTTPS only) is switched on in production with COOKIE_SECURE=true.
 */
public final class SessionCookie {

    public static final String NAME = "radar_session";

    private SessionCookie() {
    }

    public static String create(String token, boolean secure) {
        return build(token, SessionStore.LIFETIME, secure);
    }

    public static String clear(boolean secure) {
        return build("", Duration.ZERO, secure);
    }

    public static String read(HttpServletRequest request) {
        if (request.getCookies() == null) {
            return null;
        }
        for (Cookie cookie : request.getCookies()) {
            if (NAME.equals(cookie.getName()) && !cookie.getValue().isBlank()) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private static String build(String value, Duration maxAge, boolean secure) {
        return ResponseCookie.from(NAME, value)
                .httpOnly(true)
                .secure(secure)
                .sameSite("Strict")
                .path("/")
                .maxAge(maxAge)
                .build()
                .toString();
    }
}
