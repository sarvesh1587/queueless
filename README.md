# QueueLess

**Less waiting. Better scheduling. Smarter service.**

An outpatient (OPD) queue and appointment platform for hospitals with several branches. It manages patient flow. It does not diagnose, and it never decides how urgent a patient is.

## What it does

| Who | Working now |
| --- | --- |
| Patient | Books, moves and cancels visits, joins a queue from home, follows the token and the estimated wait on a phone, answers waitlist offers, rates a visit |
| Reception | Registers patients, checks them in, gives walk-in tokens, calls, skips, holds and moves tokens |
| Doctor | Own queue, start and complete a visit, pause the queue, numbers of the day, time off |
| Branch manager | Live board, rooms, waiting room screens, announcements, staff, reports |
| Hospital admin | Branches, departments, visit types, doctors, schedules, holidays, queues and their calling rules, audit log, reports with CSV, what-if simulation |
| Platform admin | Approves hospitals, usage without patient data, accounts, message delivery, settings |
| Waiting room | A screen with tokens and rooms, opened by a secret link, never with a name |

Under the surface:

- **Fair queue.** Authorised priority gives a capped head start and waiting time always catches up, so nobody waits for ever. [How it works](docs/queue-engine.md)
- **Safe under load.** Token numbers without gaps or duplicates and no double bookings, tested with parallel requests against real PostgreSQL.
- **Live screens.** WebSocket messages only say that something changed. If RabbitMQ or Redis stops, tokens and bookings go on and the screens refresh by themselves.
- **Protected accounts.** Two-step sign-in, confirmed email addresses, lockout and rate limits, and sessions that end at once when they are revoked.
- **Easy to watch.** Metrics, a dashboard, alert rules and traces that follow a request through RabbitMQ.
- **Separate hospitals.** Four independent layers keep one hospital's data from another, and a test calls every endpoint as every role and as another hospital.

## Screens

All data below belongs to the invented sample hospital. No real patient appears.

**Reception: the live board of every queue**

![Reception board with three queues, the token now with each doctor and the people waiting](docs/screenshots/reception.png)

| The patient's phone | The doctor's own queue |
| --- | --- |
| <img src="docs/screenshots/patient.png" alt="Patient view with token A-13, four people ahead and an estimated wait of 40 to 75 minutes" width="260"> | <img src="docs/screenshots/doctor.png" alt="Doctor view with the numbers of the day and the next patients" width="520"> |

**Waiting room screen: tokens and rooms, never a name**

![Waiting room screen with the token now served in three rooms](docs/screenshots/waiting-room.png)

**Reports**

![Reports with waiting times, missed visits and charts for the last seven days](docs/screenshots/reports.png)

**Sign-in**

![Sign-in page](docs/screenshots/sign-in.png)

## Technology

Java 21, Spring Boot 4.2, PostgreSQL 18, Redis 8, RabbitMQ 4.4, React 19, TypeScript, Vite, Tailwind CSS, Docker Compose, GitHub Actions. One application with strict module borders, not microservices: [Architecture](docs/architecture.md).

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

### Try it with a sample hospital

Set `SAMPLE_DATA_PASSWORD` in `.env` to a password of at least 10 characters **before the first start** (or run `docker compose up -d` again after setting it). The application then creates "Sample City Hospital" with four doctors, 160 invented patients, a month of history and, between 9 am and 8 pm Indian time, queues that are busy right now. Everything on the screens is calculated from those stored records. Never set it in production.

Sign in with that password as:

| Email | Role |
| --- | --- |
| `admin@sample.queueless.local` | Hospital admin |
| `manager@sample.queueless.local` | Branch manager |
| `reception@sample.queueless.local` | Reception |
| `meera@sample.queueless.local` | Doctor (also `kabir`, `farah`, `nikhil`) |
| `patient@sample.queueless.local` | Patient, with a token in Dr Meera Iyer's queue |

A demo that shows the most in two minutes: open reception and the patient in two windows (one of them private), complete the visit as Dr Meera, press **Call** at reception, and watch the patient's phone view change by itself.

### Emails and text messages

Nothing is sent until you set `MAIL_MODE=smtp` or `SMS_MODE=http`. Until then messages are written to files and marked as captured, never as sent. Read them with:

```sh
docker compose exec backend sh -c "ls var/mail; cat var/mail/*"
```

If another project already uses a port, change `WEB_PORT`, `POSTGRES_PORT`, `REDIS_PORT`, `RABBITMQ_UI_PORT` or `API_PORT` in `.env`. After changing `WEB_PORT`, change `PUBLIC_URL` too: live updates are accepted only from that address.

**After updating the code**, run the setup-env script again. It adds new settings to your `.env` and keeps the ones you have.

**Docker inside WSL, without Docker Desktop:** put `wsl -u root --` before the Docker commands. WSL stops an idle distribution, and the application with it, so keep a window open with `wsl -u root -- sleep infinity`. The containers start again by themselves.

`docker compose down` stops everything and keeps the data. `docker compose down -v` also deletes the data.

## Develop

You need Java 21 and Node.js 22.12 or newer.

Backend, from `backend/`. Docker must be running, because the tests start real PostgreSQL, Redis and RabbitMQ containers.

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

## Dashboards and traces

```sh
docker compose --profile monitoring up -d
```

This adds [Grafana](http://localhost:3001) (user `admin`, password `GRAFANA_PASSWORD` from `.env`), [Prometheus](http://localhost:9090) with its alerts, and [Jaeger](http://localhost:16686). They may use up to 900 MB of memory, so they do not start by default. For traces, also set `TRACING_ENABLED=true` in `.env` before starting.

To see two backend instances share the work:

```sh
docker compose -f compose.yaml -f compose.scale.yaml up -d --wait
```

## Load test

```sh
SAMPLE_DATA_PASSWORD=... node scripts/load-test.mjs 100 60   # requests per second, seconds
```

It sends a realistic mix: patients checking their token, the live board, free times, patient search, new tokens and a 30-day report. The goal is that 95% of the answers take less than 300 ms at 100 requests per second.

Measured on 30 December 2026 on a 4-core Linux machine that ran the whole stack and the test itself: 4,985 requests in 45 seconds at 100 per second, none failed, 95% took less than 18 ms and 99% less than 45 ms. That is after a warm-up. In the first half minute after a cold start, Java is still compiling its code and 95% took about 2.3 s in an earlier run.

## Design notes

- [Interview guide](docs/interview-guide.md): likely questions about the design, short answers, and where the code is
- [Architecture](docs/architecture.md): modules, how a call travels, messaging, what happens when a part fails, database, differences from the plan
- [Queue engine](docs/queue-engine.md): token states, ranking, waiting time estimate, what settles each race
- [Foundation decisions](docs/foundation.md): sessions and tenant isolation
- [Deploy to AWS](docs/deploy-aws.md)
- [API contract](docs/api/openapi.json)

## Settings

All settings are environment variables, described in [.env.example](.env.example). The application refuses to start if a required one is missing. In production, set `COOKIE_SECURE=true` and `API_DOCS_ENABLED=false`, leave `SAMPLE_DATA_PASSWORD` empty, and serve the site over HTTPS. A real pilot also needs a legal review of how patient data is kept and deleted.
