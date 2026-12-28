-- Slice 1: storing postings and a log of every fetch.

-- When a failing source may be tried again (exponential backoff, R6). NULL means "any time".
ALTER TABLE sources ADD COLUMN next_attempt_at TIMESTAMPTZ;

CREATE TABLE companies (
    id              BIGSERIAL PRIMARY KEY,
    name            TEXT NOT NULL,              -- as first seen, e.g. "Scale AI, Inc."
    normalized_name TEXT NOT NULL UNIQUE        -- for matching, e.g. "scale ai"
);

CREATE TABLE postings (
    id               BIGSERIAL   PRIMARY KEY,
    source_id        TEXT        NOT NULL REFERENCES sources (id),
    external_id      TEXT        NOT NULL,      -- the source's own id for the posting
    company_id       BIGINT      NOT NULL REFERENCES companies (id),
    title            TEXT        NOT NULL,
    location         TEXT,
    description_text TEXT,
    url              TEXT,
    posted_at        TIMESTAMPTZ,               -- when the company published it, if the source says
    first_seen_at    TIMESTAMPTZ NOT NULL,      -- when we first fetched it
    last_seen_at     TIMESTAMPTZ NOT NULL,      -- the most recent fetch that still listed it
    UNIQUE (source_id, external_id)             -- R2: the same posting can never be stored twice
);

CREATE INDEX postings_newest_idx ON postings ((COALESCE(posted_at, first_seen_at)) DESC, id DESC);

CREATE TABLE fetch_log (
    id           BIGSERIAL   PRIMARY KEY,
    source_id    TEXT        NOT NULL REFERENCES sources (id),
    started_at   TIMESTAMPTZ NOT NULL,
    finished_at  TIMESTAMPTZ,
    status       TEXT        NOT NULL CHECK (status IN ('running', 'success', 'failed')),
    fetched      INTEGER,
    inserted     INTEGER,
    updated      INTEGER,
    error        TEXT,
    raw_response TEXT        -- only kept for failed fetches, to debug format changes
);

CREATE INDEX fetch_log_source_idx ON fetch_log (source_id, started_at DESC);
