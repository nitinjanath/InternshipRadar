-- Slice 3: accounts (R7), profiles (R8) and match scores (R9).
-- Every table that belongs to a user cascades on delete, so deleting a user removes all their data (R18).

CREATE TABLE users (
    id            BIGSERIAL   PRIMARY KEY,
    email         TEXT        NOT NULL UNIQUE,   -- stored lower-case
    password_hash TEXT        NOT NULL,          -- bcrypt, never the password itself
    created_at    TIMESTAMPTZ NOT NULL
);

-- A logged-in browser holds a random token in a cookie; only its SHA-256 hash is stored here,
-- so a leaked database can't be used to log in.
CREATE TABLE sessions (
    token_hash TEXT        PRIMARY KEY,
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX sessions_user_idx ON sessions (user_id);

CREATE TABLE profiles (
    user_id          BIGINT      PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    resume_text      TEXT        NOT NULL DEFAULT '',
    skills           TEXT[]      NOT NULL DEFAULT '{}',
    locations        TEXT[]      NOT NULL DEFAULT '{}',
    grad_year        INTEGER,
    degree           TEXT CHECK (degree IN ('bachelors', 'masters', 'phd')),  -- for PhD/Master's-only postings
    include_keywords TEXT[]      NOT NULL DEFAULT '{}',
    exclude_keywords TEXT[]      NOT NULL DEFAULT '{}',
    alert_threshold  INTEGER     NOT NULL DEFAULT 70 CHECK (alert_threshold BETWEEN 0 AND 100),
    daily_alert_cap  INTEGER     NOT NULL DEFAULT 10 CHECK (daily_alert_cap BETWEEN 0 AND 50),
    updated_at       TIMESTAMPTZ NOT NULL
);

-- One row per (user, posting, scorer version) for postings that pass the user's hard filters.
CREATE TABLE matches (
    user_id        BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    posting_id     BIGINT      NOT NULL REFERENCES postings (id) ON DELETE CASCADE,
    scorer_version TEXT        NOT NULL,
    score          INTEGER     NOT NULL CHECK (score BETWEEN 0 AND 100),
    reasons        JSONB       NOT NULL,     -- list of human-readable strings
    created_at     TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, posting_id, scorer_version)
);
CREATE INDEX matches_user_score_idx ON matches (user_id, scorer_version, score DESC);
