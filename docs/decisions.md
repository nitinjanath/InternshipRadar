# Design decisions

Short notes on why things are built the way they are, newest slice last.

## Slice 0: skeleton

**One repo with `backend/` and `frontend/` folders.** The two halves change together slice by slice,
so keeping them in one repository means one commit and one CI run covers a whole feature.

**Gradle (with the wrapper) as the backend build tool.** The spec doesn't name one. Gradle's build
file is short and readable, and the checked-in wrapper (`gradlew`) means nobody needs Gradle installed;
it downloads the exact version itself.

**Plain SQL with Spring's `JdbcClient` instead of JPA.** The spec allows either. Writing the SQL by hand
keeps every query visible, and the features ahead (upserts with `ON CONFLICT` for idempotent ingest,
`jsonb` reasons, text arrays in profiles) are plain in SQL and awkward in JPA.

**Flyway migrations are numbered SQL files, added per slice.** `V1__sources.sql` creates only the
`sources` table, which the health page reports on. Each later slice adds its own tables, so the schema
grows with the features instead of starting with unused tables.

**Spring Security is not added yet.** It's in the stack, but adding it locks every endpoint by default.
It comes in Slice 3 together with accounts, where it can be configured and tested properly.

**Spring Boot serves the built React app.** The Docker build copies the frontend's `dist/` into
Spring Boot's `static/` folder, so production is one container on one port and there are no CORS rules.
In development, Vite's proxy sends `/api` calls to Spring Boot to get the same effect.

**Tests use a real PostgreSQL through Testcontainers.** An in-memory database like H2 behaves
differently from PostgreSQL (arrays, `jsonb`, `ON CONFLICT`). Testing against the real thing means a
passing test means the SQL really works.

**Frontend tests cover plain functions, not rendered components.** Testing rendered React components
usually needs extra libraries (Testing Library, jsdom) that aren't in the stack. For now, logic lives in
small React-free modules like `health.ts`, which Vitest can test directly.

**Configuration comes from environment variables with local defaults.** `application.yml` and
`docker-compose.yml` read env vars and fall back to harmless local values, so `docker compose up`
works from a clean checkout. Real secrets go in `.env`, which git ignores.

## Slice 1: Greenhouse ingest

**Greenhouse's public Job Board API, checked before building.** `GET boards-api.greenhouse.io/v1/boards/{token}/jobs?content=true`
needs no login and is documented for public use; the docs only say requests "may be rate limited" and link no
terms restricting reading. The list response already includes `company_name` and `first_published`, so one
request per company is enough.

**Each company board is its own source (`greenhouse:asana`, `greenhouse:databricks`, ...).** A typo in one
board token then fails only that board, backoff and (in Slice 2) closed-posting detection work per board,
and the health page shows exactly which board is broken. Adding a company is one line in `config/companies.yml`.

**`companies.yml` is re-read at every fetch run.** Editing the list takes effect within 30 minutes without
a restart. The on/off switch (R6) lives in the same file as a `disabled:` list, because there is no admin UI
(a non-goal); the `sources.enabled` column mirrors it so the health page can show it.

**Idempotency comes from the database, not from Java code.** `UNIQUE (source_id, external_id)` plus
`INSERT ... ON CONFLICT DO UPDATE` means storing the same posting twice is impossible, even if two fetches
ever overlapped. PostgreSQL's `RETURNING (xmax = 0)` tells us whether each row was new, for the fetch log counts.

**Politeness is in one place, `PoliteHttpClient`.** Every request has a descriptive User-Agent (configurable
with `USER_AGENT`) and requests to the same host are at least 1 second apart. Sources can't make HTTP calls any
other way, so a new source is polite automatically.

**Backoff is stored in the database as `sources.next_attempt_at`.** After the n-th failure in a row a source
is skipped for 15 min × 2^(n-1), capped at 12 hours, and a success resets it. Keeping it in the table (not in
memory) means a restart doesn't make the app hammer a source that was failing.

**Raw responses are kept only for failed fetches**, in `fetch_log.raw_response` (truncated to 200 KB). Saving
every response would cost about 40 MB per run; failures are when the raw body is actually needed to debug a
format change.

**A `Clock` bean instead of `Instant.now()`.** Tests swap in a clock they can move forward, which is how the
backoff and staleness tests check "15 minutes later" without waiting.

**The database runs on port 5433 on the host.** Port 5432 is often taken by a PostgreSQL installed directly on
the machine; 5433 avoids that clash. Inside Docker it is still the standard 5432.
