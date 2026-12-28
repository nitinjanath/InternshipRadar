package com.internshipradar.ingest;

import java.time.Instant;

/**
 * A posting exactly as a source reported it, before we store or clean it further.
 * externalId must be unique within its source; together (source, externalId) identify a posting.
 */
public record RawPosting(
        String externalId,
        String company,
        String title,
        String location,
        String descriptionText,
        String url,
        Instant postedAt) {
}
