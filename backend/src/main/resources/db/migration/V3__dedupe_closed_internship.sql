-- Slice 2: duplicate detection (R3), closed postings (R4) and internship classification (R5).

ALTER TABLE postings
    ADD COLUMN missed_fetches INTEGER     NOT NULL DEFAULT 0,  -- successful fetches in a row that didn't list it
    ADD COLUMN closed_at      TIMESTAMPTZ,                     -- set after 3 misses; cleared if it reappears
    ADD COLUMN dedupe_key     TEXT,                            -- company|title|city, see DedupeKey.java
    ADD COLUMN is_internship  BOOLEAN     NOT NULL DEFAULT FALSE;

-- Existing rows get dedupe_key and is_internship filled in by PostingRecomputer when the app starts.

-- What users see: open postings, with each job shown once even if several sources list it (R3).
-- For each dedupe key, the source that listed it first is its "primary" source. Postings from the
-- primary source are shown; the same job from any other source is hidden. Two postings with the same
-- key on ONE source are both kept: they are usually different teams that use the same title.
-- Postings with no key yet are never hidden.
CREATE VIEW visible_postings AS
WITH primary_source AS (
    SELECT DISTINCT ON (dedupe_key) dedupe_key, source_id
    FROM postings
    WHERE closed_at IS NULL AND dedupe_key IS NOT NULL
    ORDER BY dedupe_key, first_seen_at, id
)
SELECT p.*
FROM postings p
LEFT JOIN primary_source ps ON ps.dedupe_key = p.dedupe_key
WHERE p.closed_at IS NULL
  AND (ps.source_id IS NULL OR ps.source_id = p.source_id);

CREATE INDEX postings_dedupe_key_idx ON postings (dedupe_key);
CREATE INDEX postings_source_last_seen_idx ON postings (source_id, last_seen_at);
