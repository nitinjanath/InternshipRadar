-- Slice 4: application tracker (R12) and funnel (R13).
CREATE TABLE applications (
    id           BIGSERIAL   PRIMARY KEY,
    user_id      BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    posting_id   BIGINT      NOT NULL REFERENCES postings (id),
    status       TEXT        NOT NULL DEFAULT 'saved'
                 CHECK (status IN ('saved', 'applied', 'interviewing', 'offer', 'rejected', 'withdrawn')),
    applied_on   DATE,                      -- a calendar date in the user's own time zone
    follow_up_on DATE,
    notes        TEXT        NOT NULL DEFAULT '',
    responded_at TIMESTAMPTZ,               -- first time it reached interviewing/offer/rejected (see ApplicationRules)
    created_at   TIMESTAMPTZ NOT NULL,
    updated_at   TIMESTAMPTZ NOT NULL,
    UNIQUE (user_id, posting_id)            -- one application per posting per user
);
CREATE INDEX applications_user_idx ON applications (user_id, follow_up_on);
