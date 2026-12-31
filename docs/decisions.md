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

## Slice 5: alerts and the second and third sources

**Alerts are claimed before they are sent.** For each user, one short transaction inserts an `alerts` row per
posting it is about to email, then the email goes out and the rows become `sent` (or `failed`). Because
`UNIQUE (user_id, posting_id, channel)` rejects a second claim, a posting can never be emailed twice; the cost is
that a crash or mail error between claim and send loses that alert instead of repeating it, which is the side R14
asks us to err on. Failed alerts aren't retried, for the same reason, and don't count against the daily cap.

**Two runs at once take turns per user.** The claim transaction starts with `SELECT ... FROM profiles ... FOR
UPDATE`, which locks that user's profile row. A second run waits there, then counts the alerts the first one
just claimed, so both can't see "3 left today" and send 3 each. The R14 test starts two runs together with a
slowed-down fake mailer and checks exactly 10 distinct postings were sent with a cap of 10.

**One email per run, not one per posting.** Every posting is still alerted once, but several matches found in the
same run arrive together, best score first. That respects the cap and is far less noisy. The daily cap counts
postings, per UTC day, because profiles don't store a time zone yet.

**Only new postings are alerted.** A posting must have been first seen in the last 3 days (`ALERT_NEW_WITHIN`).
Otherwise saving a profile for the first time would email the 10 best of thousands of old postings, which is
the list's job, not an alert's.

**Email goes through a tiny `AlertMailer` interface.** The real one uses Spring's mail starter (added with the
builder's approval) over plain SMTP, so Mailpit works locally and any provider works later by changing
environment variables. Tests swap in a fake that records messages, so they need no mail server.

**The GitHub list is read from its JSON file, not its README.** Community lists such as
vanshb03/Summer2027-Internships (MIT licence) generate their README table from `.github/scripts/listings.json`,
which has a stable id per row, an `active` flag and posting dates. Parsing JSON is sturdier than parsing a
markdown table. Rows marked inactive are skipped, so they close after three fetches like any vanished posting.
We chose this list over SimplifyJobs' larger one because SimplifyJobs' repo has no licence.

**List rows have no description, so one is built from the facts the row has** (list name, season, sponsorship).
Their scores therefore come mostly from the title; pasting a description when adding by hand helps scoring.

**Manual add uses the URL as the posting's external id.** Adding the same URL again updates that posting instead
of duplicating it (R2), and the usual cross-source check hides it if another source already lists the job (R3).
It always counts as an internship, since the user added it on purpose, and it is never closed by missed fetches
because the manual source never fetches; for the same reason health never calls it stale. Like every posting it
is shared, so all users see it scored against their own profile. Only that one posting is re-scored on add.

**"Three sources run on schedule."** The scheduler runs Greenhouse boards and GitHub lists every 30 minutes; the
manual source has nothing to fetch, so it runs when the user submits the form. All three are `sources` rows and
appear in the source filter.

**A leading work mode is not part of the city.** With a second source running, real data showed Greenhouse writing
"Hybrid - New York, NY" where the list wrote "New York, NY", so the same Coinbase job appeared twice. The dedupe
key now drops a leading "Hybrid", "Remote", "On-site" or "In-office" plus a dash or colon before taking the city.
Keys are recomputed at startup, so existing postings pick this up without a migration.

## UI pass

**One stylesheet with colour variables, no UI library.** The redesign (top bar, cards, score rings, reason chips,
coloured status pills) is plain CSS in `index.css`, with colours and spacing as CSS variables at the top, so there
is no new dependency and the whole look can be changed in one place. A media query restacks pages below 760px.

**Alert settings are now on the Profile page.** The threshold and daily limit were stored with the profile but had
no inputs, so they could only stay at 70 and 10. They now have a slider and a number box under "Email alerts".

## Autofill (Chrome extension and AI drafts)

**A Chrome extension, because forms live on other sites.** The app cannot reach into a Greenhouse or Lever page,
but a content script can. It is plain JavaScript with no build step, loaded unpacked, so every line is readable;
the matching rules live in `extension/fields.js` as pure functions with `node --test` tests built from labels on
real forms.

**It never submits, and never overwrites.** The spec allows drafting but not applying automatically, so the
extension only types into fields, picks options, and outlines what it changed; it never presses the form's
buttons. Fields that already hold a value are skipped, so running it twice is harmless and your own edits win.

**Some questions are always left to you.** Demographic questions (gender, race, veteran, disability, pronouns)
and "how did you hear about us" are never filled or drafted: the answers are personal and voluntary, and a wrong
guess would be worse than a blank. Yes/no questions on work authorization and sponsorship are filled only if you
answered them on the Autofill page.

**Dropdowns are pressed like a real mouse.** Greenhouse's dropdowns ignored a lone `mousedown` or arrow key, so
the extension sends the full pointer and mouse sequence. Lever hides its radio buttons and draws its own, so
visibility is checked on the label. Both were found by running the extension against live forms.

**The extension has its own token, which opens only two endpoints.** The session cookie is SameSite=Strict and
should not leave the app, so the options page takes a separate token (`irx_…`, stored only as a SHA-256 hash, one
per user). The filter accepts it only under `/api/autofill/extension/`, so a leaked token can read your form
details and ask for drafts, nothing more. Making a new token or pressing Disconnect cancels the old one. Only the
background worker holds the token and calls the API; job sites never see it.

**AI drafts call the Claude API over plain Java HTTP.** One `POST /v1/messages` with `java.net.http` needs no new
dependency. The model is `claude-opus-5-5` at medium effort, with Anthropic's server-side fallback switched on so
a declined request is retried on another model instead of failing. The system prompt says to use only facts from
the resume and write `[placeholders]` otherwise, and the job page and question are wrapped in tags and marked as
data, so text on a job page cannot instruct the model.

**Drafting is off without a key, capped per day, and never logged.** With `ANTHROPIC_API_KEY` empty the endpoints
answer 503 and the UI says how to switch it on. Each user gets `AI_DRAFTS_PER_DAY` drafts per UTC day (an
in-memory counter, so a restart resets it; good enough for a personal app). Only the timing is logged, never the
resume, question, draft or token (R20). Resume text goes to Anthropic only when you press Draft.

## Slice 6: labels, evaluation, embedding-v2

**Labels measure the ranking; they don't change it.** A label is one row per user and posting (good or bad),
private and deleted with the account. If labels also nudged scores, the evaluation would be grading the
scorers on answers they had already been shown.

**A shuffled sort for labeling.** Labeling only the top of keyword-v1's list would give embedding-v2 few
chances and make keyword-v1 look better than it is. `sort=shuffled` orders postings by a hash of their id and
the user's id: random-looking, but stable between pages and visits. "Unlabeled only" hides what's done.

**Ties share their places.** Scores are whole numbers, so many postings tie. When a tie crosses the cut-off at
10 or 20, each tied posting counts for its share of the remaining places (the average over every order of the
ties) instead of letting the posting id decide. Postings a scorer excluded rank last; closed postings are left
out, since they have no current score. The random baseline is printed beside the numbers so they mean something.

**The evaluation is a plain Java program run by Gradle.** `scripts/evaluate` runs `EvaluateMain`, which uses
the app's database settings and spring-jdbc without starting the app. The maths is a separate class with no
database, tested on hand-checked examples; a seeded integration test checks the printed table (R16).

**Embeddings come from a local Ollama model.** The spec left the provider open; a local model is free and
keeps the resume on the machine. `nomic-embed-text` (768 numbers per text, 275 MB) is called with Java's HTTP
client, behind an `EmbeddingProvider` interface, so no new library. Tests use a fake that counts words.

**Posting embeddings are stored; the resume's is not.** Postings are shared, so their embeddings go in
`posting_embeddings`, with a hash of the text and the model name so a change triggers recomputing. The
resume embedding is derived from personal data, so it lives only in memory, keyed by a hash, and is recomputed
after a restart (one call). Only internships are embedded: other postings keep their keyword-v1 score.

**Slow work happens before the transaction, and scorers can step aside.** Scorers got a `prepare` step that
runs outside the database transaction; embedding-v2 computes embeddings there. If it can't run (switched off,
or Ollama down) it is skipped for that run and its previous scores stay, so keyword-v1 never waits on it.

**Re-scores take turns.** A re-score deletes and re-inserts a user's rows. Startup and the first fetch now
overlap (preparing embeddings takes time), and two overlapping re-scores collided on the primary key. Each
re-score's transaction takes a Postgres advisory lock first, so their writes run one after the other; a test
runs four at once.

**Blend and stretch.** embedding-v2 = 60% similarity + 40% keyword-v1, so skills, location and graduation
year still count. On real data the model's resume-to-posting similarities sat between about 0.46 and 0.66,
so similarity is stretched from 0.50..0.65 to 0..100; the range was set from the spread of scores, not from
labels. Embedded text is capped at 2,000 characters: longer texts made the first run take about an hour.

## Slice 7: account deletion, referral drafts, deployment

**Deleting an account asks for the password again.** A session left open on a shared computer shouldn't be
enough to wipe someone's data. The users row is deleted and every user-owned table follows through ON DELETE
CASCADE; the test finds those tables from the database catalogue (every table with a user_id column), so a
table added later is checked automatically. In-memory copies (AI-draft count, resume embedding) are dropped too.
The extension token can't call it: it only opens the two extension endpoints.

**Postings someone added by hand stay after they leave.** Postings are shared and contain no personal data,
and other users may already track or have labeled them.

**Referral drafts use a fixed template, not AI.** R15 asks for a template filled with the posting and profile,
and the spec's non-goals say the app may draft but never send. Unknown parts stay as `[brackets]` so a
half-filled message is obvious. It names at most three of your skills that the posting mentions.

**One free Oracle Cloud server runs everything.** The app must stay awake to fetch every 30 minutes and send
alerts, which rules out free hosts that sleep (Render's free tier sleeps after 15 minutes and deletes free
databases after 30 days). Oracle's Always Free ARM server (2 CPUs, 12 GB) is always on and runs the same
Docker images as local development, Postgres and even Ollama included.

**Caddy for HTTPS, sslip.io for a name.** Caddy is a small web server in front of the app that gets and renews
a Let's Encrypt certificate by itself, with a three-line config. sslip.io turns the server's IP into a hostname
for free, so there's real HTTPS without buying a domain. It's infrastructure, not a library in the app.

**Brevo for email.** Its free plan sends 300 emails a day over plain SMTP, so production needs only settings,
not code. Secrets (database password, SMTP key) live in `deploy/.env` on the server, created by the setup
script with a random database password, and are never committed.

## UI pass: friendlier screens

**Rating is a separate mode.** Good fit / Bad fit buttons on every card cluttered normal browsing, and they're
only for measuring the ranking. Rating mode turns on the shuffled, not-yet-rated sample in one click and hides
scores and reasons while you rate, so the app's own opinion doesn't steer the labels it's measured against.

**The open tab lives in the address (`#/profile`).** Refreshing keeps your place and Back moves between tabs,
without adding a router library for five tabs.

**Unsaved profile edits are guarded.** The save bar says when there are unsaved changes, and leaving the tab or
closing the page asks first, since losing a pasted resume is the most annoying mistake the app could allow.

## Resume upload

**Upload a file instead of pasting.** Everyone has a resume file; few want to copy its text by hand. The server
reads the text and keeps only that: the file is never stored, so there's nothing extra to protect or delete.
The text stays visible under "Check the text we read", because PDF extraction can garble columns or symbols.

**Apache PDFBox for PDFs, nothing new for the rest.** PDFBox is the standard Java PDF library (added after
asking). A Word .docx is a zip file whose text sits in `w:t` elements of `word/document.xml`, so the JDK's own
zip and XML readers handle it, with DTDs switched off so a crafted file can't read server files.

**The file's first bytes decide its type, not its name.** A PDF starts with `%PDF` and a .docx with `PK`, so a
renamed file still works and a misnamed one gets a clear message. Uploads stop at 5 MB, and Tomcat reads past an
over-size upload so the browser gets that message instead of a dropped connection.

## Home, posting details, Not interested, CSV export

**Home answers "what should I do today?"** It reuses existing endpoints (postings with your alert threshold
and last visit, applications, funnel, profile) instead of a new dashboard API, so there's no second copy of
the ranking or follow-up rules to keep in step.

**The skills gap only names vocabulary terms.** Missing skills come from the same list of technical terms the
resume reader uses, so plain words in a description never appear as gaps; the company's own name is skipped
(Figma at Figma). Matched skills come from your skills plus your resume, the same as the scorer.

**Not interested is a table, not a label.** Labels (good/bad fit) measure the ranking and must stay unbiased;
hiding is about your list. A separate `hidden_postings` table keeps the two apart, and like every user table it
is deleted with the account, which the account-deletion test checks automatically.

**CSV is made in the browser.** The page already has the applications, so it writes the file itself: no
endpoint, nothing uploaded. Cells starting with `=`, `+`, `-` or `@` get a leading `'` so a posting title from
the internet can't run as a spreadsheet formula, and a byte-order mark makes Excel read accents correctly.

## More sources: Lever, Ashby and the Simplify list

**Lever and Ashby are two more `PostingSource` classes, like Greenhouse.** Many companies (Palantir, Zoox,
OpenAI, Ramp, Snowflake) post only on these, and both offer public, documented JSON APIs meant for showing
jobs on other sites, so no scraping is needed. Each board is its own source (`lever:palantir`, `ashby:openai`),
so the scheduler, backoff, health page and source filter needed no changes.

**Lever and Ashby boards map a board name to a company name in companies.yml.** Their APIs don't send the
company's name, and the name matters: duplicate detection compares companies across sources, so
`matchgroup` would never match "Match Group" on a GitHub list. A plain list still works and uses the board name.

**Remote jobs get "Remote" added to their places.** Lever and Ashby flag remote work in a separate field
instead of the location text, and LocationMatcher only reads the text, so a remote-friendly user would
otherwise miss them.

**The SimplifyJobs list is read with the existing GitHub list source.** It uses the same listings.json format,
with "terms" instead of "season" and an extra "category", which now go into the description so scoring sees
them ("N/A" terms are skipped). It shares no links with the vanshb03 list and more than doubles the internships.
It states no licence, so the app stores only facts and always sends people to the company's page; it can be
switched off with one line under `disabled`.

**Big companies with their own careers sites (Amazon, Google, Microsoft, Workday sites) are still left out.**
They have no public jobs API, and reading their pages would mean scraping sites whose terms don't allow it
(a non-goal). The Simplify and vanshb03 lists already include many of their internships.

## Freshness: posted-within filter and "last checked" line

**The postings list shows the past month by default.** Sources were already read every 30 minutes, but the
community lists keep a job "active" for months, so most open listings were 1 to 6 months old and the
best-match sort put old ones on top. A "Posted" filter (past 24 hours, 3 days, week, month, 3 months, any time)
keeps the list current; a posting with no posted date counts from when we first saw it.

**The cut-off is computed from the app's clock, not the database's `now()`.** The tests move a fake clock,
and a filter that used the database time couldn't be tested that way.

**A line under the page title says when sources were last checked and how many internships were posted in
the last day and week.** It makes the background updates visible, so the list doesn't look stale between visits.

**Alerts skip postings that are new to us but old.** Adding a source makes all of its listings "first seen
today", including ones posted months ago; an alert now also needs the posted date (when known) inside the
alert window, so adding a source never floods anyone's inbox.

**Daily updates need the app to be running.** The scheduler runs inside the app, so on a laptop it only fetches
while the app is open; on the server (docs/deploy.md) it runs around the clock.

**Re-scoring skips accounts deleted while it ran.** Profiles are read before the scorers prepare (computing
embeddings can take a minute), so an account deleted in between made the inserts fail, and at start-up that
stopped the app. Each user's row is now re-checked and locked (`FOR KEY SHARE`) before their scores are
written, and a start-up re-score failure is logged instead of stopping the app.

## "I applied" moves a posting to Applications

**Postings you track leave the matches list.** Once you applied to (or saved) a posting it lives on the
Applications tab, so the matches list only shows what still needs a decision. The list query skips postings with
an application unless `includeTracked=true`, which rating mode sends so the labeled sample stays fair.
Alerts skip tracked postings too.

**"✓ I applied" is the main button on each posting; "Save" keeps one for later.** "I applied" creates the
application with status applied and today's date in one step, instead of Track and then a status change.
An Undo notice follows, backed by a new `DELETE /api/applications/{id}`, which also powers "Remove" on the
Applications tab (the posting returns to your matches).

**The panel asks "Finished applying?" after you open the company's page.** The app can't see what happens on
another site, and it must never apply for you (a non-goal), so it asks you instead. Nothing is recorded until you answer.

**The status counts on the Applications tab are also filters, and the list is ordered by progress.** Offers
and interviews come first, then applied, saved, and finished ones, with due follow-ups first within each status.
