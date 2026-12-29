package com.internshipradar.auth;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

import com.internshipradar.autofill.ExtensionTokenStore;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * On every request: if the session cookie names a valid session, mark the request as that user.
 * Requests to the Chrome extension's endpoints may instead carry "Authorization: Bearer <extension token>";
 * that token is accepted nowhere else, so a leaked extension token can't read postings, applications or the resume.
 */
public class SessionTokenFilter extends OncePerRequestFilter {

    public static final String EXTENSION_PATH_PREFIX = "/api/autofill/extension/";

    private final SessionStore sessions;
    private final ExtensionTokenStore extensionTokens;

    public SessionTokenFilter(SessionStore sessions, ExtensionTokenStore extensionTokens) {
        this.sessions = sessions;
        this.extensionTokens = extensionTokens;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Optional<CurrentUser> user = Optional.empty();
        String token = SessionCookie.read(request);
        if (token != null) {
            user = sessions.findUser(token);
        }
        String header = request.getHeader("Authorization");
        if (user.isEmpty() && header != null && header.startsWith("Bearer ")
                && request.getRequestURI().startsWith(EXTENSION_PATH_PREFIX)) {
            user = extensionTokens.findUser(header.substring("Bearer ".length()).strip());
        }
        user.ifPresent(u -> SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(u, null, List.of())));
        chain.doFilter(request, response);
    }
}
