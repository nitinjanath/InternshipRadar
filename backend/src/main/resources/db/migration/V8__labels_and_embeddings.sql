-- Slice 6: labels for evaluating ranking (R16) and stored posting embeddings for embedding-v2 (R19).

-- A user's judgment of a posting: a good fit or a bad fit for them. One label per user and posting.
CREATE TABLE labels (
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    posting_id BIGINT      NOT NULL REFERENCES postings (id) ON DELETE CASCADE,
    label      TEXT        NOT NULL CHECK (label IN ('good', 'bad')),
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, posting_id)
);

-- One embedding (a list of numbers describing the posting's meaning) per posting, computed once.
-- text_hash tells when the posting's text changed, and model when a different model is configured;
-- either one means the embedding is computed again. Postings are shared, so this holds no user data.
CREATE TABLE posting_embeddings (
    posting_id BIGINT      PRIMARY KEY REFERENCES postings (id) ON DELETE CASCADE,
    model      TEXT        NOT NULL,
    text_hash  TEXT        NOT NULL,
    vector     REAL[]      NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);
