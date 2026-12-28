package com.internshipradar.applications;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/** The statuses an application can have, and how "got a response" is decided (R12, R13). */
public final class ApplicationRules {

    public static final List<String> STATUSES =
            List.of("saved", "applied", "interviewing", "offer", "rejected", "withdrawn");

    /** Hearing back in any way counts as a response, including a rejection. */
    static final Set<String> RESPONSE_STATUSES = Set.of("interviewing", "offer", "rejected");

    private ApplicationRules() {
    }

    public static boolean isValidStatus(String status) {
        return STATUSES.contains(status);
    }

    /**
     * When the application first got a response, after moving to newStatus.
     * - Moving to interviewing/offer/rejected: keep the first time, or start now.
     * - Moving back to saved/applied: the user is saying there's no response yet (e.g. fixing a mis-click), so clear it.
     * - Withdrawn: keep whatever it was; withdrawing after an interview still means you heard back.
     */
    static Instant respondedAt(String newStatus, Instant current, Instant now) {
        if (RESPONSE_STATUSES.contains(newStatus)) {
            return current != null ? current : now;
        }
        if (newStatus.equals("saved") || newStatus.equals("applied")) {
            return null;
        }
        return current;
    }
}
