package com.internshipradar.auth;

/** The logged-in user, available in controllers as @AuthenticationPrincipal CurrentUser user. */
public record CurrentUser(long id, String email) {
}
