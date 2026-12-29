# Internship Radar

Collects new internship postings from public sources, ranks them against your resume and preferences,
emails you about strong matches, and tracks your applications. Built one slice at a time; see
[docs/decisions.md](docs/decisions.md) for why things are the way they are.

**Status:** Slice 6. Version-1 core plus labels, an evaluation script and a second scorer (embedding-v2). Every 30 minutes it fetches the company boards and GitHub internship
lists in `config/companies.yml`, and you can add any posting by hand. It recognises internships, hides closed
postings and cross-source duplicates, ranks what's left for each user with reasons, emails new strong matches
(at most a daily limit, never the same posting twice), and tracks applications with a funnel summary.
A Chrome extension fills application forms from your details and can draft written answers; you always submit.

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

Open http://localhost:8080, create an account, then fill in **Profile**: paste your resume text, list skills,
preferred locations (for example `US, Remote`), graduation year and degree, and keywords for the kind of role
you want (for example `software engineer, backend`). Saving re-ranks your list immediately.
Click **Track** on a posting to add it to **Applications**, where you set its status, dates and notes;
follow-ups that are due are highlighted. **+ Add a posting by hand** (top of Postings) covers any job the sources
miss: paste its URL, company and title, and ideally the description so it can be scored well.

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

**Label postings.** Each posting has **Good fit** and **Bad fit** buttons (click again to clear). To label a
fair sample, sort by **Shuffled (for labeling)** and tick **Unlabeled only**: labeling only the top of one
scorer's list would favour that scorer. Aim for at least 100 labels; the counter above the list tracks it.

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
frontend/   React + TypeScript (Vite)
extension/  Chrome extension for autofill (plain JavaScript, no build step)
config/     companies.yml: which company job boards to watch (you maintain it)
docs/       decisions.md: one short entry per design choice
```

## Credits

- Job postings from companies' public [Greenhouse job boards](https://developers.greenhouse.io/job-board.html).
- Internship listings from [vanshb03/Summer2027-Internships](https://github.com/vanshb03/Summer2027-Internships),
  maintained by Vansh Bataviya and the CSCareers community, used under its MIT licence. Thank you!
