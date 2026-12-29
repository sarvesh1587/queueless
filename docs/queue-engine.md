# Queue engine

## Token states

```mermaid
stateDiagram-v2
  [*] --> WAITING
  [*] --> ON_HOLD: joined from home
  WAITING --> CALLED
  WAITING --> ON_HOLD
  CALLED --> CALLED: called again
  CALLED --> IN_SERVICE
  CALLED --> SKIPPED: did not come
  CALLED --> ON_HOLD
  IN_SERVICE --> COMPLETED
  IN_SERVICE --> ON_HOLD: sent for a test
  ON_HOLD --> WAITING
  SKIPPED --> CALLED
  SKIPPED --> WAITING: came back
  SKIPPED --> NO_SHOW
```

WAITING, CALLED, ON_HOLD and SKIPPED can also become CANCELLED. `TokenStatus` holds this table, every other step is refused, and the API sends with each token the actions this person may take now. The screens show exactly those buttons.

## Who is next

Staff with the right to do so may mark a token as priority, urgent or emergency. The software never suggests it. Emergencies come first. Everyone else has a score in minutes:

```
score = waited + a × max(0, waited − T) + min(150, priority + booked + returning)
```

| Setting, per queue | Default |
| --- | --- |
| Priority, urgent | 45, 120 |
| Booked and on time | 30 |
| Returning from a test | 20 |
| Limit for all bonuses together | 150 |
| `T`, `a`: after an hour each minute counts double | 60, 1 |
| After this many favoured calls in a row, a walk-in who has waited 30 minutes is next | 3 |

A bonus is a head start and it is capped, while waiting time keeps growing. After 105 minutes a walk-in has 150 points, the most a new arrival can have, so only an emergency can still overtake. `QueueRankerTest` checks this.

Booked patients wait from their appointment time or their check-in, whichever is later. Coming an hour early gains nothing. After the grace period the head start is lost and the place is kept.

## Waiting time

The estimate plays the line forward with the same ranking code: each doctor's current visit, breaks and time off, everyone waiting, and booked patients who are still expected. Visit lengths are a moving average per doctor and visit type. With few visits it leans on the planned length, and extreme values are cut.

People see a range, called an estimate. When no doctor is working there is no number at all. The first estimate each patient saw is stored, and the reports show how far it was from what happened.

`WaitTimeEstimator` is an interface, so a trained model can replace the calculation once there is data that shows it is better.

## What settles each race

| Two requests at once | Settled by |
| --- | --- |
| Two desks give a token | The row of `queue_day` is locked while its last number goes up and the token is saved, and a unique constraint backs this up. A rolled back token takes its number back, so there are no gaps, which a PostgreSQL sequence would leave |
| The same request twice | The idempotency key is stored in the same transaction |
| Two desks press Call | Both need the same lock. The second one ranks the line after the first has finished |
| Two people change one token | The same lock. If the second step no longer fits the new state it is refused, and the screen reads the queue again |
| Two people book overlapping times | An exclusion constraint in PostgreSQL |
| Two patients want one freed time | It is held as an offer for one of them at a time |

In the automated test, 40 clients give 2,000 tokens for one queue at the same time. They are numbered 1 to 2,000.
