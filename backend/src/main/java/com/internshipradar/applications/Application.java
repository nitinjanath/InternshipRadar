package com.internshipradar.applications;

import java.time.Instant;
import java.time.LocalDate;

/** One tracked application, with enough of its posting to show it in a list. */
public record Application(
        long id,
        long postingId,
        String title,
        String company,
        String location,
        String url,
        boolean postingClosed,
        String status,
        LocalDate appliedOn,
        LocalDate followUpOn,
        String notes,
        Instant respondedAt,
        Instant createdAt,
        Instant updatedAt) {

    /** Notes are private; keep them out of anything that prints this record. */
    @Override
    public String toString() {
        return "Application[id=" + id + ", postingId=" + postingId + ", status=" + status + "]";
    }
}
