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

## Slice 2: duplicates, closed postings, internship classifier

**The internship classifier is a few readable rules, not machine learning.** A title with intern,
internship or co-op is an internship unless it matches a known look-alike ("Intern Program Manager",
"Co-op Marketing"). A title that only hints at students ("Student Researcher", "Summer 2027") also needs the
description to say intern/internship. Word boundaries keep "Internal", "International" and "Internet" out.
On the 4,614 real postings it found 132 internships; every title it accepted or rejected that contains
intern/co-op/student/summer was checked by hand.

**A description mentioning interns isn't enough on its own.** Plenty of full-time descriptions say "you'll
mentor interns" or mention an intern program, so the description is only used to confirm a student-sounding title.

**Duplicates are matched on company + title + city, and only across different sources.** The key normalizes
case, punctuation and company suffixes, and keeps only the first place in the location ("San Francisco, CA" →
"san francisco"). Real boards list the same title in the same city several times (Robinhood has four
"Software Engineer, Menlo Park"), usually for different teams, so two postings on one source are never merged.
The source that listed a job first is its primary source; the same job on other sources is hidden.

**Hiding happens in a database view, `visible_postings`.** The rows stay in `postings` untouched; the view
decides what users see (open, not a cross-source duplicate). Later features (scoring, alerts) read the same
view, so they can't disagree about what counts as a visible posting.

**Closed detection counts misses per source, only on successful fetches.** After a successful fetch,
every posting from that source that wasn't listed gets `missed_fetches + 1`, and reaching 3 sets `closed_at`.
Seeing it again resets both. A failed fetch never reaches this code, so an outage can't close postings.

**Rules are re-applied to all stored postings at startup** (`PostingRecomputer`). Improving the classifier or
dedupe key then fixes old postings too, not just new ones. It takes about a second for 5,000 postings and only
writes rows that changed.

## Slice 3: accounts, profile, scoring

**Sessions are random tokens in an HttpOnly, SameSite=Strict cookie; the database stores only their SHA-256
hash.** No new dependency (no JWT library), logins survive restarts, logging out really ends the session, and
JavaScript can't read the cookie. SameSite=Strict means other sites can't make the browser send it, which is
why CSRF tokens are switched off. Passwords are hashed with bcrypt; login runs bcrypt even for unknown emails,
so response time doesn't reveal who has an account.

**Spring Boot's demo user is switched off.** By default Spring Security creates a user and prints its password
to the log, which breaks R20 and isn't needed since accounts live in our own table.

**Invalid input is answered without echoing or logging values.** Spring's default error handling logs a
warning that contains the rejected value, which for `/api/profile` could be a whole resume. `ApiExceptionHandler`
returns only field names and rules. `LogPrivacyTest` captures all output during register, login, a profile save,
an invalid save and broken JSON, checks that capture really sees app logs, and asserts that no resume text,
password or session token appears.

**Hard filters run before any scorer and are shared by all scorers** (`HardFilters`): excluded keywords
(title, company or description), preferred locations, degree level from the title (PhD, Master's/MBA), and
graduation years when the posting states them ("Grad Year: Spring 2028", "graduating between ... 2027 and ...
2028"). A posting that doesn't say something (no location, no years) is never excluded for it. The profile has
a `degree` field beyond the spec's list, because about a fifth of real internship titles are PhD- or
Master's-only.

**keyword-v1 measures skill coverage, not skill count, and gives neutral points for "no preference".**
The first version added fixed points per skill and gave zero for unset preferences; on real data the best match
scored 43, so a 70 alert threshold would never fire. Now four matched skills (a title match counts double) earn
the full 50, and an empty preference earns middle points so it neither helps nor hurts. See the class comment
for the full table.

**Skills come from the profile list plus technical terms found in the resume**, using a fixed vocabulary
(`SkillVocabulary`). Terms that are ordinary English in lower case must match exactly as written: all-caps
terms (REST vs "the rest of the team", SQL, AWS), very short terms (Go), and a few product names (Excel vs
"you will excel"). Generic words like Security, Networking and Spring were removed after they matched benefits
text and "Spring 2027" in real postings.

**All of a profile's terms are found in one scan of each description.** Checking ~20 terms one by one
against ~5,000 descriptions made saving a profile take 9.3 s; one combined, cached pattern per term list brought
it to about 3.4 s. Most of what's left is scoring all 4,614 open jobs, not only the 132 internships, so that
"Include non-internships" still shows scores. If that becomes too slow, scoring internships only is the fix.

**Every match is stored per scorer version, and results are replaced in one transaction.** `matches` holds one
row per user, posting and scorer version, so keyword-v1 and a later embedding-v2 can be compared (R16).
Re-scoring deletes and re-inserts a user's rows inside a transaction, so the list never shows a half-done state.
Scores are recomputed when a profile is saved and after every fetch run.

**The R11 filters (company, location, source, minimum score, sort, new since last visit) arrived with the
ranked list**, because the list endpoint was rewritten for scores anyway. "Last visit" is remembered by the
browser (localStorage) and sent as `newSince`; the server just filters on `first_seen_at`.

**Known limitation, to be measured in Slice 6:** skills can outweigh role fit. On real data an "Internal Audit
Intern" whose description mentions Python and SQL outranks a "Software Engineer Intern" whose description
names none of the user's skills. Include keywords such as "software engineer" are the current lever; the
labeled evaluation will show whether the weights should change.

## Slice 4: application tracker and funnel

**One application per posting per user.** `UNIQUE (user_id, posting_id)` means "Track" can't create duplicates;
tracking the same posting again answers 409. Applications keep pointing at their posting even after it closes,
and the list shows "posting closed" instead of hiding them.

**Someone else's application answers 404, not 403.** Every query filters on the logged-in user's id, so another
user's application simply isn't found, and the API doesn't confirm that the id exists.

**PATCH is a real partial update.** The body is read as raw JSON so the server can tell a field that wasn't sent
(keep it) from a field sent as `null` (clear it). A Java record would turn both into null. The row is locked
(`SELECT ... FOR UPDATE`) during the change so two quick edits can't overwrite each other.

**"Got a response" is remembered as `responded_at`, not read from the current status.** It's set the first time an
application reaches interviewing, offer or rejected (a rejection is still a response). Withdrawing afterwards keeps
it, because you did hear back. Moving back to saved or applied clears it, since that's how a mis-click gets fixed.
Response rate = responded / submitted, where submitted means anything past "saved"; it is empty (not 0%) when
nothing has been submitted yet.

**Dates are calendar dates chosen by the browser.** `applied_on` and `follow_up_on` are SQL `DATE`s, and the
React app fills in "today" in the user's own time zone when the status moves to applied. Letting the server pick
"today" in UTC would record an 8 pm Central application as the next day.

**No delete endpoint yet.** The spec's API lists GET, POST and PATCH for applications; "withdrawn" covers
abandoning one. Deleting the account (Slice 7) removes all of them.
