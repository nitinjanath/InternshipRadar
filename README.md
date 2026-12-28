# Internship Radar

Collects new internship postings from public sources, ranks them against your resume and preferences,
emails you about strong matches, and tracks your applications. Built one slice at a time; see
[docs/decisions.md](docs/decisions.md) for why things are the way they are.

**Status:** Slice 4. Fetches every company board in `config/companies.yml` from Greenhouse every 30 minutes,
recognises internships, hides closed postings and cross-source duplicates, ranks what's left for each user with
reasons, and tracks applications (status, dates, notes, follow-ups) with a funnel summary. Email alerts and
more sources are next.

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
follow-ups that are due are highlighted. Your profile is
only visible to your account and is never written to the logs.

## Choose which companies to watch

Edit `config/companies.yml`. Each entry is a Greenhouse board token (the last part of a URL like
`https://job-boards.greenhouse.io/asana`). Changes apply at the next fetch run; no restart needed.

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
frontend/   React + TypeScript (Vite)
config/     companies.yml: which company job boards to watch (you maintain it)
docs/       decisions.md: one short entry per design choice
```

## Credits

- Job postings from companies' public [Greenhouse job boards](https://developers.greenhouse.io/job-board.html).
