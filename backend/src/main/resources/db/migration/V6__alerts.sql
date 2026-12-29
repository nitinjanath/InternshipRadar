-- Slice 5: email alerts (R14).
-- One row per (user, posting, channel). The UNIQUE constraint is what guarantees an alert is never
-- sent twice: a row is inserted ("claimed") before the email goes out, and a second insert for the
-- same posting fails instead of creating a second alert.
CREATE TABLE alerts (
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    posting_id BIGINT      NOT NULL REFERENCES postings (id),
    channel    TEXT        NOT NULL CHECK (channel IN ('email')),
    status     TEXT        NOT NULL CHECK (status IN ('pending', 'sent', 'failed')),
    created_at TIMESTAMPTZ NOT NULL,       -- when it was claimed; the daily cap counts these
    sent_at    TIMESTAMPTZ,                -- set once the mail server accepted the email
    UNIQUE (user_id, posting_id, channel)
);
CREATE INDEX alerts_user_day_idx ON alerts (user_id, channel, created_at);

