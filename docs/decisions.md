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
