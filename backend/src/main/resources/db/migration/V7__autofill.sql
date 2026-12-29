-- Autofill: the facts application forms ask for, and the token the Chrome extension signs in with.
CREATE TABLE applicant_details (
    user_id           BIGINT      PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    first_name        TEXT        NOT NULL DEFAULT '',
    last_name         TEXT        NOT NULL DEFAULT '',
    phone             TEXT        NOT NULL DEFAULT '',
    city              TEXT        NOT NULL DEFAULT '',
    linkedin_url      TEXT        NOT NULL DEFAULT '',
    github_url        TEXT        NOT NULL DEFAULT '',
    website_url       TEXT        NOT NULL DEFAULT '',
    school            TEXT        NOT NULL DEFAULT '',
    major             TEXT        NOT NULL DEFAULT '',
    gpa               TEXT        NOT NULL DEFAULT '',
    work_authorized   BOOLEAN,                -- null = not answered
    needs_sponsorship BOOLEAN,
    updated_at        TIMESTAMPTZ NOT NULL
);

-- One extension token per user. Like sessions, only the SHA-256 hash is stored.
CREATE TABLE extension_tokens (
    token_hash   TEXT        PRIMARY KEY,
    user_id      BIGINT      NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE,
    created_at   TIMESTAMPTZ NOT NULL,
    last_used_at TIMESTAMPTZ
);
