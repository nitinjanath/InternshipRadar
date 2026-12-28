# Internship Radar

Collects new internship postings from public sources, ranks them against your resume and preferences,
emails you about strong matches, and tracks your applications. Built one slice at a time; see
[docs/decisions.md](docs/decisions.md) for why things are the way they are.

**Status:** Slice 0 (skeleton). The app starts, migrates the database and shows a health page.

## Run it with Docker

Needs Docker (Docker Desktop, or [Colima](https://github.com/abiosoft/colima) on a Mac).

```sh
docker compose up --build
```

- App and health page: http://localhost:8080
- Health API: http://localhost:8080/api/health
- Mailpit (catches test email): http://localhost:8025

No `.env` file is needed for local use. To change settings, copy `.env.example` to `.env`.

## Develop

Needs Java 21 and Node 22+.

```sh
docker compose up -d db mailpit          # just the database and mail catcher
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

Posting sources will be credited here as they are added.
