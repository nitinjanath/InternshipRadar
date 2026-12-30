-- "Not interested": postings a user has hidden from their list. Deleted with the user or the posting.
CREATE TABLE hidden_postings (
    user_id    BIGINT      NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    posting_id BIGINT      NOT NULL REFERENCES postings (id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (user_id, posting_id)
);
