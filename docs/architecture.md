# Architecture

One Spring Boot application, one PostgreSQL database, one React client. Checking in a patient changes the appointment, the token and the queue together. As separate services this would need a distributed transaction, for a load that one database handles easily.

```mermaid
flowchart LR
  Browser -- REST --> Nginx --> App[Spring Boot]
  Browser <-- "WebSocket: something changed" --> Nginx
  App -- "all data, outbox" --> PG[(PostgreSQL)]
  App -- "rate limits, forecasts" --> Redis[(Redis)]
  App -- "events" --> MQ[[RabbitMQ]] -- "consumers" --> App
  App --> Mail[Email and SMS providers]
```

## Modules

| Module | Responsible for |
| --- | --- |
| `auth` | Accounts, sessions, roles, invitations |
| `organization`, `branch`, `department`, `doctor` | Hospital setup, opening hours, schedules, time off |
| `patient` | Patient records, linking a record to a login |
| `appointment` | Free times, bookings, reminders, missed visits, waitlist |
| `queue` | Queues, tokens, rooms, waiting room screens |
| `scheduling` | Ranking and waiting time as plain Java, without a database. The live queue, the estimate and the simulation use the same code |
| `notification` | Inbox, email, SMS |
| `realtime` | WebSocket and who may listen to what |
| `analytics` | Reports and what-if simulation |
| `audit` | Who changed what |
| `sample` | The sample hospital, only when its password is set |
| `shared` | Errors, security, tenancy, outbox, jobs |

A module may use only the `api` package of another one, and there are no cycles. `ArchitectureTest` fails the build otherwise. There are two exceptions at the level of tables: `analytics` reads the tables of other modules, because a report joins and groups many rows, and `sample` writes them, because it has to invent a past that the real services would refuse.

## How a call travels

1. Reception presses **Call**. The request carries an idempotency key, so a repeated click or a retry after a lost answer gets the first answer again.
2. One transaction locks the queue's row for the day, ranks the people waiting, marks the winner as called, and writes the history, the audit entry and an event into the `outbox_event` table.
3. After the commit, a relay sends the event to RabbitMQ and marks it as published only when the broker confirms.
4. Consumers write the patient's notification, look for the next people to warn, and tell every connected browser that this queue changed.
5. Each browser reads the new state over REST. The live message holds identifiers only, so it can be lost, repeated or late without showing anything wrong.

Delivery is at least once. A consumer writes the event's identifier in the same transaction as its work, so a second delivery does nothing. A failing message is retried after 10 seconds, 1 minute and 10 minutes and then waits in a dead-letter queue, which the platform admin can see and send again.

## When a part fails

| Stopped | What happens |
| --- | --- |
| RabbitMQ | Everything can still be done. Events wait in the outbox and go out later. Open screens refresh every 15 seconds, patients' phones every 30 |
| Redis | Forecasts are calculated for each request. Rate limits do not apply, but the account lockout in PostgreSQL does |
| WebSocket | Screens say so and refresh every 10 seconds |
| Email or SMS provider | Each attempt is recorded with its real outcome and retried. After repeated failures a circuit breaker stops trying for 30 seconds at a time |
| One of several backend instances | Nginx sends requests to the others |
| PostgreSQL | Nothing works, and the health check says so. It is the only source of truth |

## Watching it run

The backend serves health and metrics on port 8081, which Compose does not publish. Prometheus reads it, Grafana shows one dashboard, and [alert rules](../infra/monitoring/alerts.yml) say what is worth waking someone for.

Each request has a trace. The event it causes stores the trace's ID in the outbox, because another thread publishes it later. So one trace in Jaeger shows the request and all the consumers it set off.

## More than one instance

The backend holds no state of its own. [compose.scale.yaml](../compose.scale.yaml) starts two instances behind the same nginx. On 30 December 2026 the requests were shared evenly between them, and when one was killed during 50 requests per second, none of the 1,369 requests failed.

## Database

[Flyway migrations](../backend/src/main/resources/db/migration) are the schema. What matters most:

- Every table of a hospital has `organization_id`, and foreign keys include it: `(organization_id, doctor_id)`. Even a bug cannot connect a token to another hospital's doctor.
- `appointment` has two exclusion constraints over time ranges. Overlapping visits of one doctor or one patient are impossible, whichever code path writes them.
- `queue_day` has one row per queue and day. It holds the last number and the revision, and it is the lock for the whole line.
- `queue_token` keeps the day that issued its number apart from the queue it stands in now, so a moved token keeps its printed code.
- `queue_event` and `audit_log` can only be added to. The application's database user has no right to change them.
- Free times are calculated from schedules and bookings, not stored, so a changed schedule needs no clean-up.
- Doctors, staff and patients are switched off, never deleted.

Partial indexes serve the frequent reads: tokens still in play, coming appointments to remind, outbox rows not yet published.

## Differences from the plan

| Plan | Built | Reason |
| --- | --- | --- |
| MapStruct for mapping | Static factory methods on records | The mappings are short, and a generated class would hide them |
| `branch_id` on `doctor_schedule` | Not stored | A doctor belongs to one department and so to one branch |
| Redis stores the whole queue snapshot | It stores the order and the estimates | They are the expensive part and the same for everybody. Names and rights differ per reader and stay out of Redis |
| Redis stores sessions | Read from PostgreSQL | See [Foundation decisions](foundation.md#sessions) |
| Sample hospital loaded through the services | Writes the tables directly | A month of history cannot be created through services that only know "now" |

## Known limits

- The hours doctors were with patients are measured against today's schedule, because old schedules are not kept.
- The simulation can change doctors, visit length, number of patients and the start of the day. It does not change the end of the day or single appointments.
- If the process stops between a provider accepting a message and the database noting it, that message can be sent twice.
- A tablet or browser that is asleep receives nothing. It catches up when it wakes.
- The interface is in English. All its texts are in one file, ready for translation.
