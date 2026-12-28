package com.internshipradar.ingest;

/**
 * What one fetch did: how many postings the source returned, how many were new vs. already known,
 * and how many postings this fetch marked closed because they had been missing too long.
 */
public record IngestCounts(int fetched, int inserted, int updated, int closed) {
}
