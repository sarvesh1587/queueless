# QueueLess

**Less waiting. Better scheduling. Smarter service.**

An outpatient (OPD) queue and appointment platform for hospitals with several branches. It manages patient flow. It does not diagnose, and it never decides how urgent a patient is.

## What works today

The project is built in stages. Stage 2, the foundation, is complete. Nothing beyond this list exists yet.

| Area | Working now |
| --- | --- |
| Accounts | Patient sign-up, sign-in, sign-out, password reset by email, profile |
| Sessions | Short-lived JWT and rotating refresh token in HttpOnly cookies, theft detection, immediate revocation |
| Roles | Six roles, several roles per person, switching between hospitals |
| Tenant isolation | Hibernate filter, PostgreSQL row-level security and composite foreign keys, each tested by itself |
| Platform | Flyway migrations, one error format, audit log, rate limits, OpenAPI contract |

Next: hospital setup screens, then appointments, the queue engine, realtime updates and analytics.

## Run it

You need [Docker Desktop](https://www.docker.com/products/docker-desktop/). The first build downloads several hundred megabytes.

**Windows (PowerShell)**

```powershell
powershell -ExecutionPolicy Bypass -File scripts\setup-env.ps1
docker compose up --build --wait
```

**macOS or Linux**

```sh
./scripts/setup-env.sh
docker compose up --build --wait
```

Open <http://localhost:3000> and sign in with `BOOTSTRAP_ADMIN_EMAIL` and `BOOTSTRAP_ADMIN_PASSWORD` from the new `.env` file. The API is documented at <http://localhost:8080/swagger-ui.html>.

Emails are captured, not sent, until you set `MAIL_MODE=smtp`. Read them with:

```sh
docker compose exec backend sh -c "cat var/mail/*"
```

If another project already uses a port, change `WEB_PORT`, `POSTGRES_PORT`, `REDIS_PORT` or `API_PORT` in `.env`. After changing `WEB_PORT`, change `PUBLIC_URL` too.

**Docker inside WSL, without Docker Desktop:** put `wsl -u root --` before the Docker commands. WSL stops an idle distribution, and the application with it, so keep a window open with `wsl -u root -- sleep infinity`. The containers start again by themselves.

`docker compose down` stops everything and keeps the data. `docker compose down -v` also deletes the data.

## Develop

You need Java 21 and Node.js 22.12 or newer.

Backend, from `backend/`. Docker must be running, because the tests start real PostgreSQL and Redis containers.

```sh
./mvnw test      # fast unit and architecture tests
./mvnw verify    # everything, including container tests
```

Frontend, from `frontend/`, while the Compose stack is running:

```sh
npm ci
npm run dev      # http://localhost:5173, passes /api to the backend
npm test
npm run lint
```

After changing an endpoint, update the contract and the client types together:

```sh
cd backend && ./mvnw verify -Dopenapi.update=true
cd ../frontend && npm run api:types
```

## Design notes

- [Foundation decisions](docs/foundation.md): sessions, tenant isolation, and why they work this way
- [API contract](docs/api/openapi.json)

## Settings

All settings are environment variables, described in [.env.example](.env.example). The application refuses to start if a required one is missing. In production, set `COOKIE_SECURE=true` and `API_DOCS_ENABLED=false`, and serve the site over HTTPS.
