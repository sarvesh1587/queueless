# Interview guide

What an interviewer may ask about this project, a short answer to say aloud, and the file to open when they want to see it. Open the file before the interview and read it: the second question is usually "why not the other way?".

**The project in 30 seconds.** "QueueLess runs the outpatient queue of hospitals with several branches. Patients book or join from home and see an estimated wait, reception calls the next token, and doctors run their own line. It is a Spring Boot and React application on PostgreSQL. The interesting parts are a fair queue that stays correct under parallel requests, keeping hospitals apart in one database, and going on working when Redis or RabbitMQ is down."

**Show in five minutes:** the live board next to a patient's phone view, `QueueRankerTest`, `TenantIsolationIT`, the Grafana dashboard during a load test, and one trace in Jaeger.

- [System design](#system-design)
- [Database and concurrency](#database-and-concurrency)
- [Messaging and failures](#messaging-and-failures)
- [Security](#security)
- [Java and Spring](#java-and-spring)
- [React](#react)
- [Testing and performance](#testing-and-performance)
- [Operations](#operations)
- [What I would say is missing](#what-i-would-say-is-missing)

## System design

**Why one application and not microservices?**
Checking in a patient changes the appointment, the token and the queue together. In one database that is one transaction. As three services it needs a saga and a way to undo steps, for a load one database handles easily. I kept the borders instead: a module may use only another module's `api` package, there are no cycles, and a test fails the build otherwise. If one part had to be split off, `notification` would be first: it already receives its work through events, and sending can be slow without anyone noticing.
[ArchitectureTest](../backend/src/test/java/com/queueless/ArchitectureTest.java), [Architecture](architecture.md)

**How does it scale?**
The backend keeps no session or state in memory, so more instances can run behind nginx. I tested two: requests were shared evenly, and when I killed one during 50 requests per second, none failed, because nginx tries another one. What makes that safe:

| Concern | Answer |
| --- | --- |
| Sessions | In PostgreSQL, so any instance can answer |
| Rate limits, forecasts | In Redis, shared |
| Live updates | Every instance has its own queue in RabbitMQ and tells the browsers connected to it |
| Timed jobs | Rows are taken with `FOR UPDATE SKIP LOCKED`, or the job may safely run twice |
| Publishing events | The same lock on the outbox table |

The first version of that test failed in an instructive way: nginx looked up the name once and sent nearly everything to one instance. Only the per-instance request counts showed it. An `upstream` with `resolve` fixed it.
[compose.scale.yaml](../compose.scale.yaml), [nginx.conf](../frontend/nginx.conf), [OutboxRelay](../backend/src/main/java/com/queueless/shared/messaging/OutboxRelay.java)

**What becomes the bottleneck, and what then?**
PostgreSQL, because every change goes there. In order: look at slow queries and indexes, then a read replica for reports and waiting room screens, then partition `queue_event`, `audit_log` and `notification` by month. Sharding by `organization_id` would be last. It is possible because almost every table has that column and hospitals never share a transaction. One lock is per queue and day, so a busy doctor never slows down another one.

**How would you run it on AWS?**
There are two answers. The cheap demonstration is one EC2 server with Docker Compose ([Deploy to AWS](deploy-aws.md)). For real use: an Application Load Balancer with HTTPS, the backend on ECS Fargate in two availability zones, RDS for PostgreSQL with a standby, ElastiCache, Amazon MQ, the React files on S3 and CloudFront, and secrets in Secrets Manager. The application needs no change for that, because everything is set through environment variables. That second setup is a plan and has not been built.

**What do you cache, and how do you keep it correct?**
Only the calling order and the estimates of a queue, for a few seconds. They are expensive and the same for everybody. The key contains the queue's revision number, so after a change the old entry is simply not asked for any more. Names never go into Redis. Without Redis they are calculated for each request.
[ForecastCache](../backend/src/main/java/com/queueless/queue/application/ForecastCache.java)

**CAP theorem: which side are you on?**
Tokens and bookings choose consistency: PostgreSQL is the only truth, and without it nothing is accepted. Notifications and live screens choose availability: they may be late, and they catch up.

**WebSocket, polling or server-sent events?**
WebSocket, but the message only says "queue X changed". The browser then reads the state over REST, with the normal permission checks. So a message can be lost, repeated or late without showing anything wrong, and there is slow polling underneath in case the connection breaks.
[LiveUpdates](../backend/src/main/java/com/queueless/realtime/LiveUpdates.java), [SubscriptionGuard](../backend/src/main/java/com/queueless/realtime/SubscriptionGuard.java)

## Database and concurrency

**Two receptionists press Call at the same moment. What happens?**
Both transactions lock the row of `queue_day`. The second waits, then ranks the line as it is after the first one finished, and calls the next person. In a test, 40 clients issue 2,000 tokens for one queue in parallel, and they are numbered 1 to 2,000 without a gap.
[TokenService](../backend/src/main/java/com/queueless/queue/application/TokenService.java), [What settles each race](queue-engine.md#what-settles-each-race)

**Pessimistic or optimistic locking?**
Both, for different cases. Everyone at a desk changes the same line all day, so conflicts are normal there and waiting a few milliseconds is better than failing: `SELECT ... FOR UPDATE`. Two people editing one patient's details is rare, so that uses a `@Version` column and answers 409 when the record changed meanwhile. `lock_timeout` is 3 seconds, so nothing waits for ever.

**How do you prevent double booking?**
With an exclusion constraint in PostgreSQL: the same doctor and overlapping time ranges cannot both exist. Checking first in Java is only for a friendly message, because between the check and the insert another request can win.
[V005](../backend/src/main/resources/db/migration/V005__patients_and_appointments.sql)

**Which isolation level?**
Read Committed, the default. The explicit locks and constraints cover the places where it would not be enough. Serializable would also work, but then every transaction must be ready to be repeated.

**Tell me about your indexes.**
They follow the queries. Partial indexes hold only the rows that are asked for all the time, such as outbox rows not yet published or appointments still to come, so they stay small while the tables grow. GiST indexes back the exclusion constraints. Primary keys are UUID version 7, which are ordered by time, so inserts go to the end of the index and not to random pages.

**How did you avoid the N+1 problem?**
Open Session in View is off, so a lazy query while writing the answer fails instead of hiding. Entities refer to each other by ID. A list loads its rows, collects the IDs and reads the names in one query. `StaffService.list` is a short example.
[StaffService](../backend/src/main/java/com/queueless/auth/application/StaffService.java)

**JPA or SQL?**
JPA for loading, changing and saving one record with rules. Plain SQL through `JdbcClient` for reports, bulk work and PostgreSQL features. Reports with grouping in JPA are harder to read and slower.

**How do you change the schema safely?**
Only through Flyway migrations, which run as a different database user from the application. Hibernate only checks that the schema matches. For no downtime a change comes in two releases: first add the new column and write both, later remove the old one.

## Messaging and failures

**Why the outbox pattern?**
Saving a token and sending a message are two systems, and one can fail after the other succeeded. So the event is saved in the same transaction as the change, and a relay publishes it afterwards and marks it only when the broker confirms. An event exists exactly when its change does.
[Outbox](../backend/src/main/java/com/queueless/shared/messaging/Outbox.java)

**At least once or exactly once?**
At least once, and consumers make it safe: the event's ID is saved in the same transaction as the consumer's work, so a second delivery does nothing. An email is the exception. A mail server is not part of my transaction, so in a rare crash one can go out twice.
[EventProcessor](../backend/src/main/java/com/queueless/shared/messaging/EventProcessor.java)

**What happens to a message that keeps failing?**
It is tried again after 10 seconds, 1 minute and 10 minutes, then it waits in a dead letter queue. The platform admin sees the number and can send them again.

**The patient double-clicks "Join". Two tokens?**
No. The client sends an `Idempotency-Key` and repeats the same key when no answer arrived. The server stores the first answer with the change and returns it again. A unique constraint is behind that.
[Idempotency](../backend/src/main/java/com/queueless/shared/persistence/Idempotency.java)

**Where do you use a circuit breaker?**
At the email and SMS providers, the only outside systems that are called. When half of the last ten attempts failed or were slow, sending stops for 30 seconds, then two attempts decide. Otherwise every message of a backlog would wait for its own timeout. A number the provider rightly refuses does not count as an outage. RabbitMQ and Redis do not need one: they have short timeouts and a way to go on without them.
[ProviderBreakers](../backend/src/main/java/com/queueless/notification/application/ProviderBreakers.java), [HttpSmsSenderTest](../backend/src/test/java/com/queueless/notification/application/HttpSmsSenderTest.java)

**Why RabbitMQ and not Kafka?**
I need work queues with retries per message and a dead letter queue, at a few events per second. Kafka is for a long log that many readers replay at high volume. If analytics needed the full stream later, the outbox could feed Kafka as well.

## Security

**Walk me through sign-in.**
The password is checked against a BCrypt hash. With two-step sign-in, a code from an authenticator app comes next. The answer sets two HttpOnly cookies: a JWT for 10 minutes and a refresh token for 7 days. The JWT names only the user and the session. Roles are read for each request, so removing a role or signing out works at once. That costs one or two indexed queries per request, and I chose that over a stolen token that stays valid.
[SessionService](../backend/src/main/java/com/queueless/auth/application/SessionService.java), [Sessions](foundation.md#sessions)

**Why cookies and not localStorage?**
A script injected into the page can read localStorage. It cannot read an HttpOnly cookie. The price is CSRF, because the browser sends cookies by itself, so every change needs a token that only our own page can read. `SameSite=Lax` is a second barrier.

**What if a refresh token is stolen?**
Each one works once. If a used one comes back, two parties hold it, and the whole session ends. Ten seconds of grace let two open tabs refresh together. Only hashes are stored.

**How does two-step sign-in work inside?**
TOTP, RFC 6238: an HMAC over the current 30-second step, cut to six digits. I wrote it in about 40 lines and check it against the examples in the standard. A code works once, which one conditional `UPDATE` decides even for parallel requests. Wrong codes count towards the same lockout as wrong passwords. The ten recovery codes are stored as hashes.
[Totp](../backend/src/main/java/com/queueless/auth/domain/Totp.java), [TwoFactorService](../backend/src/main/java/com/queueless/auth/application/TwoFactorService.java)

**What is hashed, and what is encrypted?**
Whatever only has to be compared is hashed: BCrypt for passwords, because people choose guessable ones, and SHA-256 for random tokens, because nobody can guess 256 bits. The two-step secret has to be read back to check a code, so it is encrypted with AES-256-GCM. The key is in the environment and not in the database. The user's ID is authenticated with it, so a value copied to another row cannot be used there.
[FieldCipher](../backend/src/main/java/com/queueless/shared/security/FieldCipher.java)

**Why are names and phone numbers not encrypted?**
Reception searches by part of a name and by the last digits of a number. Encrypted columns allow only exact matches, through an extra keyed hash. So I would encrypt the disk and the backups and rely on access control, row-level security and the audit log. If a hospital requires column encryption, partial search is what it costs. No diagnosis or address is stored at all.

**How do you keep hospitals apart?**
In four layers: the hospital comes from the session on the server and never from the request, Hibernate adds it to every entity query, PostgreSQL row-level security filters plain SQL too, and foreign keys include the hospital's ID. The application's database user owns no table, so it cannot switch row-level security off. A test calls every endpoint as every role and with another hospital's records, and a new endpoint fails that test until it is listed.
[TenantIsolationIT](../backend/src/test/java/com/queueless/branch/TenantIsolationIT.java), [AccessMatrixIT](../backend/src/test/java/com/queueless/shared/security/AccessMatrixIT.java)

**A vulnerability you found and fixed yourself?**
Account pre-hijacking. Anyone could sign up with a doctor's email address and wait. When the hospital later added that address as staff, the stranger's account got the role. Now such an account is handed over: its password and sessions end, and only the owner of the mailbox can set a new password.
[AccountsService](../backend/src/main/java/com/queueless/auth/application/AccountsService.java), `accountOpenedByAStrangerIsHandedToTheOwnerOfTheAddress` in [AccountProtectionIT](../backend/src/test/java/com/queueless/auth/AccountProtectionIT.java)

**The OWASP Top 10, briefly:**

| Risk | Here |
| --- | --- |
| Broken access control | `@PreAuthorize` on services, four tenant layers, the access matrix test |
| Injection | Parameters in every query. React escapes text, and a Content Security Policy blocks foreign scripts |
| Cryptographic failures | BCrypt, AES-GCM, random tokens stored as hashes |
| Security misconfiguration | The application does not start without its secrets, API docs are off by default, our containers do not run as root, metrics have a port that is not published |
| Vulnerable components | Trivy checks Java and npm libraries in CI |
| Authentication failures | Lockout, rate limits, two-step sign-in, the same answer for a wrong password and an unknown email |
| Logging failures | An audit log the application can only add to, a request ID in every log line, no personal data in logs |

**How does rate limiting work?**
A counter in Redis for a fixed window, raised by a Lua script so that it always gets an expiry time. A fixed window allows a short burst at its edge, which is acceptable for sign-in. A sliding window or token bucket would be fairer for a public API. If Redis is down the limit is open, but the lockout in PostgreSQL still counts.
[RateLimiter](../backend/src/main/java/com/queueless/shared/security/RateLimiter.java)

## Java and Spring

**SOLID, with examples from the code:**

| Principle | Example |
| --- | --- |
| Single responsibility | `QueueRanker` only ranks. It knows no database, so the live queue, the estimate and the simulation share it |
| Open for extension, closed for change | A new event consumer is a new bean. Its queues, retries and dead letter queue are set up by themselves |
| Liskov substitution | The capturing and the real email sender can be swapped by a setting, and callers do not notice |
| Interface segregation | `Contacts.OfUsers` and `Contacts.OfPatients` are two small interfaces, each implemented by the module that owns the data |
| Dependency inversion | `shared` declares `SessionDirectory`, and `auth` implements it |

**Which design patterns?**
Strategy (`WaitTimeEstimator`, `EmailSender`), state machine (`TokenStatus`), observer (Spring events and RabbitMQ), chain of responsibility (security filters), transactional outbox, circuit breaker, repository.

**What does `@Transactional` do, and when does it not work?**
Spring wraps the bean in a proxy that opens and ends the transaction. A call inside the same object does not pass the proxy, so its annotation has no effect. By default only unchecked exceptions roll back. I use `TransactionTemplate` where the border must be visible, for example to hash a password before the transaction, because that takes a quarter of a second and would hold a connection.
[AccountService](../backend/src/main/java/com/queueless/auth/application/AccountService.java)

**Java 21 features you use?**
Records for requests, answers and events, switch expressions that must cover every enum value, pattern matching for `instanceof`, and text blocks for SQL. Virtual threads are off. The limit here is ten database connections and not threads, so they would only move the waiting.

**How are errors returned?**
One `@RestControllerAdvice` turns every exception into Problem Details (RFC 9457) with a stable code, a message and the request ID. The client decides by the code and never by the text.
[GlobalExceptionHandler](../backend/src/main/java/com/queueless/shared/error/GlobalExceptionHandler.java)

## React

**How do you manage state?**
Most of it belongs to the server, so TanStack Query holds it: caching, retries and refreshing after a change. The chosen branch is in the address, so a link or a reload shows the same one. Forms use React Hook Form with Zod. What is left is small enough for `useState`, so there is no Redux.

**How do you keep client and server types the same?**
The backend writes its OpenAPI file, a test fails if the saved one is old, and TypeScript types are generated from it. A renamed field breaks the client's build and not the page.

**What about an expired token?**
The client gets a 401, refreshes once and repeats the request. If several requests fail together they share one refresh.
[client.ts](../frontend/src/lib/api/client.ts)

**Is hiding a button security?**
No, only convenience. The API checks every request by itself.

## Testing and performance

**How do you test?**
Fast unit tests for rules such as ranking and codes. Integration tests on real PostgreSQL, Redis and RabbitMQ in containers, because locks, constraints and row-level security do not exist in H2. Client tests use the real routes and pages with a fake server. A test also stops RabbitMQ in the middle to prove that tokens still work.

**How fast is it?**
At 100 requests per second, 95% of the answers took less than 20 ms, measured on a 4-core machine that ran everything, including the test. That is a small test on one machine, so say it that way. The slowest is the 30-day report, at about 50 to 200 ms.
[load-test.mjs](../scripts/load-test.mjs)

**How do you test code that depends on the time?**
A `Clock` is injected, and tests move it.

## Operations

**How would you notice a problem before users call?**
Prometheus collects metrics, Grafana shows them, and alert rules cover slow answers, errors, events that are not published, a paused provider and a full connection pool. The best single number is the age of the oldest event not yet published: it grows when anything between the database and the broker breaks.

```sh
docker compose --profile monitoring up -d   # Grafana :3001, Prometheus :9090, Jaeger :16686
```

[alerts.yml](../infra/monitoring/alerts.yml)

**How do you follow one request?**
Each request has a trace ID that is in every log line and, with `TRACING_ENABLED=true`, in Jaeger. The trace would normally end at the outbox, because another thread publishes the event later. So its ID is saved with the event, and one trace shows the click at reception and the consumers it set off.
[TraceContexts](../backend/src/main/java/com/queueless/shared/messaging/TraceContexts.java)

**Why no hospital name in the metrics?**
Each value of a label creates a new time series, so thousands of hospitals would make Prometheus slow. It would also put one hospital's numbers where others may look.

**How is it released?**
The CI workflow runs all tests, checks the contract and the libraries, then starts the whole stack and signs in. Images are built in two stages, and the backend stops gracefully. Liveness and readiness are separate, so an instance gets no requests before it is ready.
[ci.yml](../.github/workflows/ci.yml)

## What I would say is missing

Saying this first is stronger than being asked. More limits are listed in [Architecture](architecture.md#known-limits) and [Foundation decisions](foundation.md#known-limits).

- No real email or SMS provider has been connected. Messages are written to files and shown as captured.
- The CI workflow has not run yet, because the code is not on GitHub.
- The interface is in English only.
- The estimate is a simulation and not machine learning. There is no real data yet to train or compare a model.
- PostgreSQL is a single server without a standby, and restoring a backup has not been practised.
- Storing real patients' data needs a legal review under India's DPDP Act, including how long it is kept.
