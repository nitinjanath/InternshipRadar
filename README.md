# Internship Radar

Collects new internship postings from public sources, ranks them against your resume and preferences,
emails you about strong matches, and tracks your applications. Built one slice at a time; see
[docs/decisions.md](docs/decisions.md) for why things are the way they are.

**Status:** Slice 7, version 1 complete. Every 30 minutes it fetches the company boards and GitHub
internship lists in `config/companies.yml` (you can also add any posting by hand), hides closed postings and
cross-source duplicates, and ranks the internships for each user with reasons (by default only those
posted in the past month; a "Posted" filter goes from the past 24 hours to any time), using two scorers you can
compare with your own labels. It emails new strong matches (with a daily limit), tracks applications with a
funnel, drafts referral requests for you to send, and a Chrome extension fills application forms. You can
delete your account and all its data at any time. It deploys to a free Oracle Cloud server: [docs/deploy.md](docs/deploy.md).

![Home: new strong matches, follow-ups due, funnel and setup checklist](docs/screenshots/home.png)

| Ranked postings | Details and skills gap | Applications and funnel |
|---|---|---|
| ![Postings](docs/screenshots/postings.png) | ![Details](docs/screenshots/details.png) | ![Applications](docs/screenshots/applications.png) |

## How it fits together

```mermaid
flowchart LR
    subgraph Sources["Public sources"]
        GH["Greenhouse, Lever and Ashby boards<br/>(config/companies.yml)"]
        GL["GitHub internship lists"]
        MA["Added by hand"]
    end
    subgraph App["Spring Boot app (Java 21)"]
        SCH["Scheduler<br/>every 30 min"] --> ING["Ingest<br/>dedupe, close, classify"]
        ING --> SC["Scorers<br/>keyword-v1, embedding-v2"]
        SC --> AL["Alerts<br/>daily cap, once per posting"]
        API["REST API<br/>/api/..."]
    end
    GH & GL --> ING
    MA --> API
    DB[("PostgreSQL 16<br/>Flyway migrations")]
    ING & SC & AL & API <--> DB
    OL["Ollama<br/>nomic-embed-text<br/>(optional, local)"] -.-> SC
    AL --> MAIL["SMTP<br/>Mailpit locally, Brevo in production"]
    UI["React + TypeScript UI"] <--> API
    EXT["Chrome extension<br/>(fills forms, never submits)"] <-- token --> API
    API -.->|"AI drafts, if a key is set"| CL["Claude API"]
    EV["scripts/evaluate"] --> DB
```

- **Sources** each implement one `PostingSource` interface, so a new source never touches the rest.
- **Ingest** stores postings idempotently by (source, external id), marks a posting closed after 3 missed
  fetches, hides the same job seen on two sources, and flags which postings are internships.
- **Scorers** implement one `Scorer` interface; every score is stored with its version, so
  `scripts/evaluate` can compare them against your Good fit / Bad fit labels.
- Each user's data (profile, matches, applications, alerts, labels, autofill details) is private and
  deleted with the account. Why each part is built the way it is: [docs/decisions.md](docs/decisions.md).

## Run it with Docker

Needs Docker (Docker Desktop, or [Colima](https://github.com/abiosoft/colima) on a Mac).

```sh
docker compose up --build
```

- App and health page: http://localhost:8080
- Health API: http://localhost:8080/api/health
- Mailpit (catches test email): http://localhost:8025

No `.env` file is needed for local use. To change settings, copy `.env.example` to `.env`.

The first fetch starts about 10 seconds after the app starts and takes about a minute
(one request per board, spaced out to be polite).

## First use

Open http://localhost:8080, create an account, then fill in **Profile**: upload your resume (PDF, Word .docx or .txt), list skills,
preferred locations (for example `US, Remote`), graduation year and degree, and keywords for the kind of role
you want (for example `software engineer, backend`). Saving re-ranks your list immediately.
Click **Track** on a posting to add it to **Applications**, where you set its status, dates and notes;
follow-ups that are due are highlighted. **+ Add a posting by hand** (top of Postings) covers any job the sources
miss: paste its URL, company and title, and ideally the description so it can be scored well.

**Home** is the first screen: new postings scoring at or above your alert threshold since your last visit,
follow-ups due today, applications sent and response rate, and a checklist of what's left to set up.

**Posting details:** click a posting's title for its full description, why it scored what it did, and a
skills gap: the skills it names that you have (from your skills and resume) and the ones you don't, so you
know what to put on your resume or learn. **Not interested** hides a posting for good (with Undo); tick
**Show only postings I hid** to bring one back.

**Export:** **Export CSV** on Applications downloads your tracker for Excel or Google Sheets.

**Referral drafts:** **Ask for a referral** in a posting's details shows a short message asking someone at the company
for a referral, filled from the posting, your profile and your Autofill details, with `[brackets]` for what
the app can't know. Copy it, edit it, send it yourself: the app never sends anything to a person.

**Delete your account:** at the bottom of **Profile**. It asks for your password, then permanently deletes the
account and everything tied to it.

**Alerts:** after each fetch, new postings (first seen in the last 3 days) that score at or above your
**alert threshold** are emailed to you in one message, best first, up to your **daily alert limit** (default 10,
counted per UTC day; 0 turns alerts off). Each posting is emailed at most once, ever. Locally the emails land in
Mailpit at http://localhost:8025. Your profile is
only visible to your account and is never written to the logs.

## Measure the ranking (labels, two scorers, evaluation)

Every posting gets two scores: **keyword-v1** (skills, keywords, location and graduation year) and, if you
switch it on, **embedding-v2** (how close the posting's meaning is to your resume, blended 60/40 with
keyword-v1). The list shows `SCORER_VERSION` (default `keyword-v1`).

**Switch on embedding-v2** (free, runs on your Mac, your resume never leaves it):

```sh
brew install ollama
ollama serve                    # leave running, or: brew services start ollama
ollama pull nomic-embed-text    # once, about 275 MB
EMBEDDING_PROVIDER=ollama ./gradlew bootRun    # from backend/
```

The first run embeds every internship (about a minute for 3,000); after that only new ones. If Ollama is
not running, embedding-v2 pauses and keeps its last scores; keyword-v1 is unaffected.

**Label postings.** Press **Rate postings** above the list. Rating mode shows postings you haven't rated, in
a random but stable order, with scores and reasons hidden so they don't sway you; mark each **Good fit** or
**Bad fit** (click again to clear). Labeling only the top of one scorer's list would favour that scorer. Aim
for at least 100; the banner counts them. Press **Done rating** to go back to your ranked list.

**Evaluate:**

```sh
scripts/evaluate                          # everyone with labels
scripts/evaluate --email you@example.com  # just you
```

For each scorer it prints precision at 10 (share of the top 10 you labeled good), how many of your good fits
are in its top 20, and the random baseline (what a shuffled list would get), then writes
`evaluation-results.csv` (users by id, not email). Only postings that are still open count.

### Results

Not measured yet: this needs at least 100 labels from real use. The table from `scripts/evaluate` goes here.

## Autofill applications (Chrome extension)

The `extension/` folder is a Chrome extension that fills Greenhouse and Lever application forms with your
details and lists the written questions, each with a **Draft** button. It never presses Submit or any other
button of the form: you read every field, attach your resume file, and submit yourself.

1. In the app open **Autofill**, fill in your application details and save.
2. Press **Connect the extension** and copy the token (shown once).
3. In Chrome open `chrome://extensions`, turn on **Developer mode**, press **Load unpacked** and pick `extension/`.
4. Open the extension's **Options**, paste the token, keep `http://localhost:8080` (or your server's address),
   and press **Save and test**.
5. Open a job application on `job-boards.greenhouse.io` or `jobs.lever.co`: a panel appears at the bottom right.
   Press **Fill my details**. On other sites, click the extension's toolbar icon to add the panel.

What it fills: name, email, phone, city, LinkedIn/GitHub/website, school, major, GPA, graduation year, degree,
and yes/no questions about work authorization and visa sponsorship. Fields that already have something in them
are left alone. Questions about gender, race, ethnicity, veteran status, disability or how you heard about the
job are never filled or drafted.

**AI drafts** use Claude through the Anthropic API. Set `ANTHROPIC_API_KEY` (from
https://console.anthropic.com) before starting the app; without it everything else works and drafting says it is
off. Pressing **Draft** sends your resume text, the question and the job description to Anthropic; nothing is
sent otherwise. Drafts stick to facts in your resume and put `[placeholders]` where they'd need something it
doesn't say. Each user gets `AI_DRAFTS_PER_DAY` drafts a day (default 30). The token only opens the two
extension endpoints, so a leaked token cannot read or change your profile; **Disconnect** cancels it.

## Deploy

To let friends sign up from a link, run it on a free Oracle Cloud server with HTTPS and real email (Brevo):
step-by-step in [docs/deploy.md](docs/deploy.md). It uses `deploy/docker-compose.prod.yml`, with Caddy in
front for automatic HTTPS, and a nightly database backup.

## Choose which companies and lists to watch

Edit `config/companies.yml`. Changes apply at the next fetch run; no restart needed.

- `greenhouse:` board tokens, the last part of a URL like `https://job-boards.greenhouse.io/asana`.
- `github_lists:` GitHub repos (`owner/repo`) whose internship list is kept in `.github/scripts/listings.json`.
  These lists have no job descriptions, so their postings are scored mainly on the title.
- `disabled:` source ids to switch off without deleting them, e.g. `github:vanshb03/Summer2027-Internships`.

## Develop

Needs Java 21 and Node 22+.

```sh
docker compose up -d db mailpit          # just the database (host port 5433) and mail catcher
cd backend && ./gradlew bootRun           # API on :8080
cd frontend && npm install && npm run dev # UI on :5173, proxies /api to :8080
```

## Test

```sh
cd backend && ./gradlew test   # JUnit 5 + Testcontainers (starts a real PostgreSQL 16)
cd frontend && npm test        # Vitest
```

On a Mac with Colima, Testcontainers needs to know where Docker is:

```sh
export DOCKER_HOST=unix://$HOME/.colima/default/docker.sock
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE=/var/run/docker.sock
```

## Layout

```
backend/    Spring Boot API (Java 21), Flyway migrations in src/main/resources/db/migration
scripts/    evaluate: ranking quality per scorer from your labels
deploy/     production compose file, Caddyfile, server setup, update and backup scripts
frontend/   React + TypeScript (Vite)
extension/  Chrome extension for autofill (plain JavaScript, no build step)
config/     companies.yml: which company job boards to watch (you maintain it)
docs/       decisions.md: one short entry per design choice
```

## Credits

- Job postings from companies' public [Greenhouse](https://developers.greenhouse.io/job-board.html),
  [Lever](https://github.com/lever/postings-api) and
  [Ashby](https://developers.ashbyhq.com/docs/public-job-posting-api) job board APIs.
- Internship listings from [vanshb03/Summer2027-Internships](https://github.com/vanshb03/Summer2027-Internships),
  maintained by Vansh Bataviya and the CSCareers community, used under its MIT licence. Thank you!
- Internship listings from [SimplifyJobs/Summer2027-Internships](https://github.com/SimplifyJobs/Summer2027-Internships),
  maintained by the Pitt Computer Science Club and Simplify. Only the facts (company, title, place, link) are
  read, and every posting links to the company's own page. Thank you!
