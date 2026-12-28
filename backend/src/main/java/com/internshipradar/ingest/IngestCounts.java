package com.internshipradar.ingest;

/** What one fetch did: how many postings the source returned, and how many were new vs. already known. */
public record IngestCounts(int fetched, int inserted, int updated) {
}
