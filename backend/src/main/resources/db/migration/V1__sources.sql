-- One row per place we collect postings from (Greenhouse, a GitHub list, manual add, ...).
-- Slice 0 only creates the table so the health endpoint has something to report on;
-- Slice 1 adds postings, companies and fetch_log.
CREATE TABLE sources (
    id                   TEXT PRIMARY KEY,            -- stable id from PostingSource.id(), e.g. 'greenhouse'
    name                 TEXT        NOT NULL,
    enabled              BOOLEAN     NOT NULL DEFAULT TRUE,
    last_success_at      TIMESTAMPTZ,
    consecutive_failures INTEGER     NOT NULL DEFAULT 0
);
