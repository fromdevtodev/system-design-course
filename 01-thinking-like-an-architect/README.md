# 01 · How to Think Like a Software Architect

> [![YouTube](https://img.shields.io/badge/-YouTube-FF0000?style=flat-square&logo=youtube&logoColor=white)](https://www.youtube.com/watch?v=FNucyattXoY) Written chapter for the video **How to Think Like a Software Architect** — *System Design: From Developer to Software Architect*, by From Dev to Dev.
> It follows the video in the same order, with more detail, extra diagrams and the full Java code.
> Next: 02 · Monolith vs Microservices _(planned)_

**Northside Clinic** is a fictional clinic used as a running example. It is not a real company, and nothing here describes any real company's architecture. The numbers and the code are illustrative.

## What you will take away

- How to turn a vague request into functional requirements, quality attributes and constraints.
- How to design the simplest thing that could work, and say *why* it is enough for now.
- How to find the point where a design breaks, and where to enforce a rule that must never be broken.
- How to prove the rule holds, with a Java and Spring Boot project you can run.
- How to record the decision so someone else can understand it later.

## Contents

1. The request
2. What success means
3. The simplest design
4. Where it breaks
5. Where the rule lives
6. Trade-offs
7. A failure
8. Write it down
9. The method, common mistakes and exercises
10. The code, explained
11. References

---

## 1. The request

A product manager walks over to your desk: *"We need a website where patients can book appointments at our clinic. It's simple. A form, an API, a database."*

It sounds simple, and that is exactly the problem. Before you write a single line of code, the questions start arriving:

- Can two patients book the same time slot?
- What happens if the database goes down halfway through a booking?
- How many people will use this on a normal day, and on the worst day?
- Which of these questions matter now, and which are premature?

This is the job of a software architect. **Not** drawing boxes. **Not** picking the trendiest technologies. The job is to take a vague request and turn it into a design you can defend, with decisions you can explain: *under these conditions, this choice is reasonable; here is what we give up; here is what would make us reconsider.*

### The method

We will apply seven steps to Northside:

1. **Understand** what success means: requirements, constraints and assumptions.
2. Build the **simplest design** that could work.
3. Find **where it breaks**.
4. **Fix what matters**, where the data lives.
5. **Compare** the alternatives honestly, as trade-offs.
6. **Test** the design against a failure.
7. **Record** the decision.

### A request is not a design

Notice what we skipped. We did not start with microservices, a message broker or a cache. We did not even choose a database yet.

A **request** tells you what someone wants. A **design** describes how a system will behave. **Requirements** are the distance between the two, and the rest of this chapter is about crossing it.

---

## 2. What success means

### Three kinds of requirement

| Kind | Question it answers | Northside examples |
|---|---|---|
| **Functional** | What does the system do? | See free slots · book a slot · cancel a booking · confirm the booking |
| **Quality attributes** | How well must it do it? | No double booking · feels instant · no lost bookings · failures do not corrupt data · patient data is protected · cheap and simple to operate |
| **Constraints** | What limits do we not get to choose? | One small team · first version · limited budget · payments out of scope |

Architecture is mostly shaped by the second and third kinds, because **they are the ones that conflict**.

The functional requirements are short. A patient can see the available time slots, book a slot, cancel a booking, and the system confirms the booking. Anyone could build that in a weekend. So why does it deserve an architect? Because of *how well it has to behave*.

### From a wish to a testable requirement

*"No double booking"* is a wish, and you cannot test a wish. A **quality attribute scenario** states a requirement so it can be verified. It has six parts:

- **Source**: who or what generates the stimulus.
- **Stimulus**: the condition that arrives.
- **Artifact**: the part of the system that is stimulated.
- **Environment**: the conditions, such as normal operation or overload.
- **Response**: what the system does.
- **Response measure**: how you quantify it.

The measure is the decisive part. Without it the scenario cannot be tested. Not every scenario needs all six parts, but it always needs a response and a measure (Bass, Clements, Kazman, *Software Architecture in Practice*; SEI).

Here are two scenarios for Northside:

| Part | Correctness scenario | Speed scenario |
|---|---|---|
| Source | Two patients | A patient |
| Stimulus | Request the same slot at the same time | Presses **Book** |
| Artifact | The booking application and its database | The booking application |
| Environment | Normal operation | A normal day |
| Response | Confirm **at most one** booking and tell the other patient clearly | Answer the request |
| **Response measure** | **Zero double bookings, ever** (absolute) | Answered within a target **the business sets**, measured at the 95th percentile (a negotiation) |

Notice the difference in kind. The first measure is absolute. The second is a negotiation.

### Not everything at once

You cannot maximize every quality at once. A design that is extremely available may be harder to keep strictly correct. A design that is extremely cheap will have fewer safety nets. A quality attribute is not a checkbox: it is a **priority**, and priorities need an order.

For Northside the order is:

1. **Correctness.** A double booking sends two people to the same appointment, a real cost for real people.
2. **Durability.** A lost booking is a broken promise.
3. **Speed and scale.** They matter, but only after 1 and 2 are safe.

This order is a judgement for *this* clinic. Another product could order them differently. The point is to choose explicitly.

### Assumptions

We do not know how many patients Northside will have, and we should not invent a number just to feel precise. Instead we **state assumptions** and say what would change if they were wrong:

- One small team, one clinic, no evidence of extreme traffic.
- Payments are out of scope. A confirmation email can come later and must never undo a booking.
- Any number you do use is labelled *illustrative* (for example, "twelve milliseconds" between two taps in the video).

Assumptions are not a weakness. They are what makes a design **honest**: *under these conditions, this choice is reasonable.* When a condition changes, the decision can be reconsidered. We come back to this in section 8.

---

## 3. The simplest design

Now the simplest design that could possibly work: a client, an application with the booking logic, and one relational database. Three boxes, nothing else.

```mermaid
flowchart LR
  C["Client<br/>web / mobile"] -->|"POST /bookings"| A["Booking application<br/>modular monolith"]
  A -->|"SQL"| D[("Relational database<br/>providers · patients · bookings")]
```

**Why one application, not several services?** One team, one product, and no evidence that any part must be deployed or scaled on its own. Splitting now would add network calls, deployments and new ways to fail, in exchange for benefits we have no use for. We keep the code **modular inside**, so splitting stays possible later (episode 02).

**Why a relational database?** Our most important requirement is correctness. Relational databases give us transactions and constraints, so the database itself can refuse data that breaks the rules. That feature matters a lot in section 5.

### The data model

The data model is the decision that is hardest to undo later, so look at it now.

```mermaid
erDiagram
  PROVIDERS ||--o{ BOOKINGS : "has"
  PATIENTS  ||--o{ BOOKINGS : "makes"
  PROVIDERS {
    int id PK
    text name
  }
  PATIENTS {
    int id PK
    text name
  }
  BOOKINGS {
    bigint id PK
    int provider_id FK
    int patient_id FK
    timestamptz starts_at
    text status "active or cancelled; rows are never deleted"
  }
```

A booking is **never deleted**: it has a `status`, either `active` or `cancelled`. That keeps history, and it sets up the rule in section 5: only *active* bookings compete for a slot.

### The booking flow

1. The patient picks a slot and presses **Book**.
2. The request reaches the application.
3. The application **checks** whether the slot is still free.
4. If it is free, the application **saves** the booking and confirms. If not, it tells the patient the slot is gone.

Simple, readable and easy to test. In fact every test passes, because tests usually run one request at a time: one request checks, one request saves, and the result is correct. The design looks finished. That is the dangerous moment in any design: when it works in every situation you thought to try.

---

## 4. Where it breaks

Now add reality. It is two minutes before ten in the morning. Northside has exactly one appointment left today, at ten o'clock, and two patients want it. Alex taps **Book**. Twelve milliseconds later, Sam taps **Book** too. Those numbers are illustrative, but the situation is not: requests overlap all the time.

Both requests start the same routine: *check the slot, save the booking.* Slow time down and watch one step at a time.

```mermaid
sequenceDiagram
  participant A as Alex's request
  participant S as Sam's request
  participant DB as Database (slot 10:00)
  A->>DB: SELECT active bookings for 10:00
  DB-->>A: none (free)
  S->>DB: SELECT active bookings for 10:00
  DB-->>S: none (free)
  Note over A,S: The gap: nothing prevents a second request here
  A->>DB: INSERT booking (Alex)
  DB-->>A: OK
  S->>DB: INSERT booking (Sam)
  DB-->>S: OK
  Note over DB: Two active bookings. Invariant broken.
```

1. **Both read free.** Alex's request reads the slot and the database says it is free. Before Alex saves anything, Sam's request reads the same slot and gets the same answer. Both answers were true when they were given.
2. **Both write.** Alex's request saves a booking and the database accepts it. Sam's request, which still believes the slot is free, saves a booking too, and the database accepts that one as well, because nothing in the database says it should not.
3. **One slot, two patients.** The result is one appointment and two patients. A rule the business considers fundamental has been broken. Nothing crashed. There was no error and no alert. The system happily confirmed both.

### A race condition

This is a **race condition**: the correctness of the result depends on the exact timing of two requests. In the code, the *check* and the *save* look like one action, but they are two separate steps, and another request can fit between them. **The gap is the whole bug.**

You might think this is rare. It is rare in tests. In production, with real traffic, it is only a matter of when. And the worst part is that it stays invisible until two patients show up for the same appointment.

### The same gap in other places

The same gap hides elsewhere: a patient double clicks and sends two requests; a patient opens two tabs; a phone retries a request after a bad connection. The cause differs every time but the shape is the same: **two requests, one check, one gap**. Whenever you see a check followed by a write, ask what happens if two of them overlap. (Retries get their own treatment in episodes 11 and 13.)

---

## 5. Where the rule lives

### Not in the interface, not in the backend check

| Where we could fix it | Why it does not work |
|---|---|
| **The interface** (disable the Book button) | It stops one patient who double-clicks, but Sam's screen knows nothing about Alex's click. The two requests never meet in the interface. |
| **A harder check in the backend** | Check twice, check right before saving: it is still a check followed by a save, and another request can still fit in between. You make the gap smaller; you do not remove it. |
| **The database, at write time** | The one place that sees every write to that slot, in a single order. **Enforce the rule where the data lives.** |

### State the invariant

First, state the rule precisely. An **invariant** is a condition that must always be true. Ours:

> For any provider and any time, there is **at most one active booking**.

Note the word *active*: a cancelled booking must not block the slot forever.

### Enforce it with a partial unique index

```sql
CREATE UNIQUE INDEX one_active_booking
  ON bookings (provider_id, starts_at)
  WHERE status = 'active';
```

A partial unique index enforces uniqueness **only among the rows that satisfy the predicate**, without constraining the others ([PostgreSQL: Partial Indexes](https://www.postgresql.org/docs/current/indexes-partial.html)). Two *active* bookings for the same provider and time cannot coexist, whatever the application does and whatever the timing, while cancelled bookings never block anyone.

Replay the race:

```mermaid
sequenceDiagram
  participant A as Alex's request
  participant S as Sam's request
  participant DB as Database (partial unique index)
  A->>DB: INSERT booking (Alex)
  DB-->>A: OK (committed)
  S->>DB: INSERT booking (Sam)
  DB-->>S: ERROR 23505 unique_violation
  Note over S: Application maps it to 409: slot just taken, offer the next free time
```

Same timing, same two requests, and now the result is correct. The failed insert is reported with SQLSTATE **`23505`** (`unique_violation`) ([PostgreSQL error codes](https://www.postgresql.org/docs/current/errcodes-appendix.html)).

One practical note: you cannot create this index on a table that already contains two active bookings for the same slot. PostgreSQL refuses with `could not create unique index ... is duplicated`. Add the constraint *before* the data exists, or clean up the duplicates first.

### Prove it under concurrency

How do you know the rule really holds? Not with a test that sends one request. Write the test that **tries to break it**: start a few dozen requests for the same slot at the same moment, then assert that **exactly one succeeds** and the others get a clear rejection. It fails on the naive design and passes on the fixed one, which is how you know the design is *better*, not merely *different*. Section 10 walks through this test in Java.

### Audit the invariant

One more habit: a rule you care about deserves a question you can ask the data.

```sql
SELECT provider_id, starts_at, count(*) AS active_bookings
  FROM bookings
 WHERE status = 'active'
 GROUP BY provider_id, starts_at
HAVING count(*) > 1;
```

With the unique index this returns no rows, always. For rules the database cannot enforce by itself, a query like this, run on a schedule, is how you find out something is wrong **before a patient does**.

### A rejection is an outcome

A rejection is not the end of the story. The application must treat it as an **expected outcome, not a crash**: map it to a normal response (for example HTTP `409 Conflict`), tell Sam the slot was just taken and offer the next free time. A good design plans what the user sees when the rule says no.

```mermaid
stateDiagram-v2
  [*] --> active: book (index enforces one active per slot)
  active --> cancelled: cancel
  cancelled --> [*]
  note right of active
    Only rows in this state
    are covered by the partial unique index
  end note
```

### Other ways to enforce a rule

The unique index is not the only tool. The others need a **materialized slot row** to act on (see `03_alternatives.sql` in section 10).

| Mechanism | How it works | Watch out for |
|---|---|---|
| **A. Partial unique index** | The schema refuses a second active booking. | Only expresses "uniqueness" style rules. |
| **B. Conditional update** | `UPDATE slots SET booked_by = … WHERE id = … AND booked_by IS NULL`, then check that exactly **one row** changed. | The application must treat "0 rows" as "slot just taken". |
| **C. Explicit row lock** | `SELECT … FOR UPDATE` on the slot row; a second transaction waits its turn. | Lock contention on hot rows; every code path must use the lock. |
| **D. SERIALIZABLE isolation** | The database may abort one of two conflicting transactions (SQLSTATE `40001`). | The application **must retry** the whole transaction. |

### A transaction alone is not enough

A word of caution. Wrapping the check and the save in a transaction does not, by itself, fix this. In PostgreSQL's default isolation level (*Read Committed*), each query sees a snapshot as of the moment that query began, and ordinary reads do not lock rows, so two transactions can both read the slot as free. What fixes it is a constraint, a lock or a stricter isolation level. The transaction only gives you the **place** to use them. See [PostgreSQL: Transaction Isolation](https://www.postgresql.org/docs/current/transaction-iso.html).

### Choosing for Northside

For this rule, **A** is the simplest and the hardest to get wrong, because the rule lives in the schema, not in every piece of code that might write bookings. B to D make sense when the rule is more complex than a uniqueness check.

### The cost of the index

Nothing is free. The database must maintain the index as bookings are made and cancelled, so writes get a little more expensive. For a clinic, that cost is small compared with the cost of a double booking. We accept it and say so: that is what a trade-off means. (A partial index also reduces the work, because it is not updated for rows outside its predicate; see [PostgreSQL: Partial Indexes](https://www.postgresql.org/docs/current/indexes-partial.html).)

---

## 6. Trade-offs

Every choice so far was a trade-off. A trade-off is not a list of pros and cons. It is a statement: *we accept this cost, to get this benefit, under these assumptions.*

| Decision | We gain | We pay | We reconsider if… |
|---|---|---|---|
| Modular monolith (not services) | One deployment, one place to debug, no network between modules | Coupled deployment, shared scaling | Several teams, or a part that must scale or release independently |
| Relational database | Transactions and constraints for our key rule | Less flexibility for some access patterns | Main queries stop fitting the model |
| Synchronous booking answer | The patient knows now whether the slot is theirs | The request waits for the database | — (a confirmation email can be asynchronous and must never undo a booking) |

### What we deliberately did not add

- **A cache.** There is no performance problem to solve yet, and a cache of availability can show slots that are already taken.
- **A message broker, a search engine.** Each is a good tool for a problem we have not demonstrated.

### Cheap and expensive to change

Not every decision weighs the same. The web framework for the interface can be changed over a few months. The **shape of your data** and **where your key rules live** are far more expensive to change once real bookings exist. A rule of thumb: spend design effort where reversing a decision is costly, and move fast where it is cheap. *This is a judgment, not a law.* Episode 18 treats reversibility more formally.

---

## 7. A failure

A design is not finished until you have tested it against a failure. Suppose the database becomes unavailable while a patient is booking. What should the patient see? What should the system do?

- **Never confirm a booking that was not saved.** Return a clear error and let the patient try again. A failed booking is a bad moment; a false confirmation is a broken promise.
- **Detect it** with timeouts and health checks, and show a clear message. Make sure that trying again is safe.
- **Decide with the business** how long the clinic can be down and how much data it can afford to lose. Those numbers do not come from the engineer.

### The ambiguous case

There is one subtle case. If the connection drops *after* the database saved the booking but *before* the answer reached the application, the application cannot know what happened.

```mermaid
sequenceDiagram
  participant App as Application
  participant DB as Database
  App->>DB: INSERT booking
  DB-->>DB: commit succeeds
  DB--xApp: response lost (connection drops)
  Note over App: Did it commit? The application cannot tell.
  Note over App,DB: Never confirm without knowing. Making retries safe comes later (idempotency).
```

We do not solve it here, but we **name it**, because naming a risk is part of the design. Later in the course we will see how to make retries safe (episodes 11 and 13).

### Slow is worse than down

A related failure is more dangerous than an outage. A database that is **down** fails fast and the error is clear. A database that is **slow** makes requests wait, waiting requests pile up behind each other, and the patient stares at a spinner. So every call to the database needs a **timeout**, and every timeout needs a **clear message** for the user. (This is a general reliability principle presented here without figures; episodes 11 and 16 go deeper.)

---

## 8. Write it down

The last step is the one most teams skip. An **Architecture Decision Record (ADR)** is a short document that captures one decision with its context and consequences. A common format (Michael Nygard, 2011) has five parts: a **title** that states the decision, a **status** (proposed, accepted…), the **context** (the facts and forces behind the decision), the **decision** in one clear sentence, and the **consequences**, both benefits and costs.

Ours might read like this:

```markdown
# ADR-001: Modular monolith with a relational database for Northside bookings

## Status
Accepted

## Context
One small team, a first version, no evidence of extreme traffic. Correctness (no double
booking) matters most, then durability. Payments are out of scope.

## Decision
We will build a modular monolith backed by a relational database, and enforce the rule
"one active booking per provider and time" with a partial unique index.

## Consequences
+ Simple to operate and debug. The key rule holds under concurrency.
- Deployment and scaling are coupled.
- Revisit if the team grows, if a module needs independent scaling or release, or if
  access patterns stop fitting the relational model.

## Revisit when
- A second team needs to release on a different schedule.
- Booking response time keeps missing the target the business set.
- One module needs to scale far more than the rest.
```

The best part of an ADR is the sentence about **when to revisit it**. Do not write *"if it gets big"*. Write **signals you can observe**. When one of them happens, you reopen the decision; until then, you do not.

Why bother? Because in two years nobody remembers why. A record turns an opinion into a decision with a reason, and tells future engineers when it is safe to change it.

---

## 9. The method, common mistakes and exercises

### The method, again

1. Understand the requirements and the constraints.
2. State your assumptions.
3. Build the simplest design.
4. Find where it breaks.
5. Enforce the rules that must never break **where the data lives**.
6. Compare alternatives as trade-offs.
7. Test the design against a failure.
8. Record the decision.

Architecture is not about knowing the most technologies. It is about making decisions under constraints, and being able to explain them.

### Common mistakes

- Starting from technology ("let's use microservices") instead of requirements.
- Treating every quality attribute as equally important.
- Inventing precise numbers instead of stating assumptions.
- "Fixing" a concurrency rule in the UI or with a second check.
- Assuming a transaction automatically makes read-then-write safe.
- Treating a constraint violation as a crash instead of an expected outcome.
- Confirming success before the data is safely stored.
- Making a decision and not writing down why.

### Check yourself

1. Give one functional requirement, one quality attribute and one constraint for a system you work on.
2. Why can two requests both read a slot as free, even inside transactions?
3. Why does a harder backend check not remove the race?
4. Why does the unique index use `WHERE status = 'active'`?
5. What should the application do when it receives `23505`?
6. Write an ADR for a decision you made recently. What would make you revisit it?
7. Rewrite "the system must be fast" as a six-part quality attribute scenario with a response measure.
8. What does a good concurrency test assert, and why does a one-request test not prove the rule?
9. Name one rule in your system that the database cannot enforce by itself. What audit query would you schedule?
10. Which decisions in your current project are expensive to reverse? Are you spending design effort there?

<details><summary>Answers (short)</summary>

1. Example: functional "book a slot"; quality "no double booking"; constraint "one small team".
2. Each query sees a snapshot as of when it began and plain reads do not lock; a transaction does not by itself serialize them.
3. It is still check-then-write; another request can fit in the gap.
4. So cancelled bookings do not block the slot; uniqueness applies only to active ones.
5. Treat it as an expected outcome: tell the user the slot is taken (for example `409`) and offer an alternative.
6. Any decision with context, the choice, consequences, and observable "revisit when…" triggers.
7. Example: source: a patient; stimulus: presses Book; environment: a normal day; response: the answer is shown; measure: within the target the business sets, at the 95th percentile.
8. That exactly one of N simultaneous attempts succeeds and the rest are rejected clearly. One request never produces the overlap that causes the bug.
9. Any cross-row or cross-table rule; the audit query counts rows that violate it and alerts on any result.
10. Typically the data model and the placement of key rules; interface libraries are cheap to change.

</details>

---

## 10. The code, explained

The code is a small **Java 21 / Spring Boot 4** project in [`code/`](code/). It is the Northside booking application from the video: the same check-then-write flow, the same table, the same index, and the concurrency test from section 5.

### Layout

```text
code/
├─ pom.xml                          Spring Boot 4.1, Java 21, PostgreSQL driver, Testcontainers 2
├─ docker-compose.yml               local PostgreSQL for running the app by hand
└─ src/
   ├─ main/
   │  ├─ java/com/fromdevtodev/northside/
   │  │  ├─ NorthsideApplication.java
   │  │  └─ booking/
   │  │     ├─ BookingController.java            POST /bookings, DELETE /bookings/{id}
   │  │     ├─ BookingService.java               the check-then-write flow
   │  │     ├─ BookingRepository.java            plain SQL with JdbcClient
   │  │     ├─ BookingExceptionHandler.java      turns rejections into HTTP 409 / 404
   │  │     ├─ BookingRequest.java, Booking.java records
   │  │     └─ SlotAlreadyBookedException.java, BookingNotFoundException.java
   │  └─ resources/
   │     ├─ application.properties
   │     └─ db/  01_schema_naive.sql · 02_fix_unique_index.sql · 03_alternatives.sql
   │             04_invariant_audit.sql · 05_seed_demo_data.sql
   └─ test/java/com/fromdevtodev/northside/booking/
      ├─ RaceReplayTest.java                      the race, replayed with no database
      ├─ PartialUniqueIndexSemanticsTest.java     what the index does and does not forbid
      ├─ ManyConcurrentAttemptsTest.java          the test that tries to break the rule
      ├─ BookingControllerTest.java               201, 409, 404, 400 over HTTP
      └─ PostgresIntegrationTest.java             shared base: one PostgreSQL container
```

### How a request flows

It is a **modular monolith**: one deployable application, with all booking code in one package, and one relational database.

```mermaid
flowchart LR
  C["POST /bookings<br/>BookingController"] --> S["BookingService<br/>@Transactional"]
  S -->|"1 · check<br/>hasActiveBooking"| R["BookingRepository<br/>JdbcClient"]
  S -->|"2 · write<br/>insert"| R
  R -->|"SQL"| D[("PostgreSQL<br/>partial unique index")]
  D -.->|"23505 unique_violation"| S
  S -.->|"SlotAlreadyBookedException"| H["BookingExceptionHandler<br/>HTTP 409"]
```

### The SQL

`01_schema_naive.sql` creates `providers`, `patients` and `bookings` exactly as in the data model above. It is correct for one request at a time and **not safe under concurrency**: nothing stops two active bookings.

`02_fix_unique_index.sql` is the partial unique index from section 5. It is the only difference between the naive design and the fixed one. The Java code is the same in both.

`03_alternatives.sql` sketches mechanisms B, C and D from the table in section 5 (conditional update, row lock, `SERIALIZABLE`) on a `slots` table. It is a reference, not something the application runs.

`04_invariant_audit.sql` is the audit query. The tests run it to prove the rule.

### The repository: the check and the write

```java
boolean hasActiveBooking(int providerId, Instant startsAt) {
    Long count = jdbc.sql("""
                    SELECT count(*)
                      FROM bookings
                     WHERE provider_id = :provider
                       AND starts_at   = :startsAt
                       AND status      = 'active'
                    """)
            .param("provider", providerId)
            .param("startsAt", utc(startsAt))
            .query(Long.class)
            .single();
    return count > 0;
}
```

This is the **check**. It is a plain read: in PostgreSQL's default isolation level it takes no lock, so two requests can both get `false` here. The `insert` method next to it is the **write**: `INSERT ... RETURNING id`, which gives back the generated id.

`BookingRepository` has no business rules. It only talks SQL.

### The service: the gap, in code

```java
@Transactional
public Booking bookWithPause(BookingRequest request, Runnable betweenCheckAndWrite) {
    // 1. Check
    if (repository.hasActiveBooking(request.providerId(), request.startsAt())) {
        throw new SlotAlreadyBookedException(request.providerId(), request.startsAt());
    }

    betweenCheckAndWrite.run(); // <- the gap: another request can fit in here

    // 2. Write
    try {
        return repository.insert(request);
    } catch (DuplicateKeyException e) { // SQLSTATE 23505, raised by the partial unique index
        throw new SlotAlreadyBookedException(request.providerId(), request.startsAt(), e);
    }
}
```

Three things to notice:

- **`@Transactional` is not the fix.** It gives the check and the write one place to live, at the default `READ COMMITTED` level, but it does not stop two transactions from both reading the slot as free. This is section 5, "A transaction alone is not enough", in code.
- **The `betweenCheckAndWrite` hook is the gap made visible.** Production code calls `book(request)`, which passes an empty hook. The tests pass a hook that waits at a barrier, so that every request has finished its check before any of them writes. That is exactly the overlap of the video timeline.
- **The index is what makes the second write fail.** Spring translates PostgreSQL's `23505` into `DuplicateKeyException`. The service turns it into a domain exception, `SlotAlreadyBookedException`, so nothing above this class needs to know about SQL error codes.

Without the index, the `catch` block never runs and the slot is double booked. With the index, the same code gives a correct result.

### The web layer: a rejection is an outcome

```java
@ExceptionHandler(SlotAlreadyBookedException.class)
ProblemDetail slotAlreadyBooked(SlotAlreadyBookedException e) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    problem.setTitle("Slot just taken");
    return problem;
}
```

Sam does not get a stack trace and a `500`. Sam gets `409 Conflict` with a clear title, which a client can turn into *"Someone booked 10:00 a moment ago"* and a list of the next free times. (Offering the next free time is a product feature this chapter leaves out; the response is the place where it would go.)

### The tests

| Test | What it proves | Needs |
|---|---|---|
| `RaceReplayTest` | Replays `Alex.read, Sam.read, Alex.write, Sam.write` step by step: 2 bookings without a constraint, 1 with it. | Nothing |
| `PartialUniqueIndexSemanticsTest` | A second active booking is refused with SQLSTATE `23505`; a cancelled booking does not block the slot; many cancelled bookings for the same slot are allowed; the audit query is empty. | Docker |
| `ManyConcurrentAttemptsTest` | Alex and Sam race (2 requests), then 30 requests race. Naive design: more than one booking succeeds and the audit query finds the violation. With the index: exactly one succeeds, the other 29 are rejected, the audit is empty. | Docker |
| `BookingControllerTest` | Over HTTP: first request `201 Created`, second `409 Conflict`; cancelling frees the slot; unknown booking `404`; missing time `400`. | Docker |

The concurrency test is the one from the video. This is its core:

```java
List<Outcome> results = runInParallel(N, this::bookTheSlot);

assertThat(count(results, BOOKED)).isEqualTo(1);
assertThat(count(results, REJECTED)).isEqualTo(N - 1);
assertThat(auditInvariant()).as("the audit query must be empty").isEmpty();
```

`runInParallel` starts N threads, one per patient. Each one calls `bookWithPause` with a hook that waits on a `CyclicBarrier` of size N, so **all N requests have checked before any of them writes**. Without that barrier a fast machine might run the requests one after another and never show the bug. With it, the race happens every time.

Two details that matter:

- Each request holds one transaction, and so one database connection, while it waits at the barrier. The test raises the connection pool to 40 so that 30 waiting requests do not starve each other.
- The same test runs against both designs. `createSchema(Design.NAIVE)` builds only `01_schema_naive.sql`; `createSchema(Design.UNIQUE_INDEX)` adds `02_fix_unique_index.sql`. One test body, two schemas, two outcomes: that is how you know the fix is *better*, not just *different*.

### Run it

You need **JDK 21**, **Maven 3.9+** and, for everything except `RaceReplayTest`, **Docker** running (the tests start their own PostgreSQL 16 container).

```bash
cd code

# Run all the tests
mvn test

# The race with no database and no Docker, using only a JDK
java src/test/java/com/fromdevtodev/northside/booking/RaceReplay.java
```

`RaceReplay` prints:

```text
naive (no constraint)  active bookings for 10:00 = 2   outcomes = {Alex=booked, Sam=booked}
with unique index      active bookings for 10:00 = 1   outcomes = {Alex=booked, Sam=rejected: unique_violation (23505)}
```

To run the application by hand:

```bash
docker compose up -d     # PostgreSQL with the schema, the index and two demo patients
mvn spring-boot:run

# Alex books 10:00
curl -i -X POST localhost:8080/bookings -H 'Content-Type: application/json' \
  -d '{"providerId":1,"patientId":1,"startsAt":"2030-01-01T10:00:00Z"}'

# Sam asks for the same slot: 409 Conflict, "Slot just taken"
curl -i -X POST localhost:8080/bookings -H 'Content-Type: application/json' \
  -d '{"providerId":1,"patientId":2,"startsAt":"2030-01-01T10:00:00Z"}'
```

The init scripts run only the first time the database volume is created. To start again from scratch: `docker compose down -v && docker compose up -d`.

To see the naive design by hand, drop the index with `docker compose exec db psql -U northside -c "DROP INDEX one_active_booking"`. A single `curl` will still be rejected by the *check*; the race needs two requests that overlap, which is exactly why the test uses a barrier.

---

## 11. References

- PostgreSQL — [Partial Indexes](https://www.postgresql.org/docs/current/indexes-partial.html) · [CREATE INDEX](https://www.postgresql.org/docs/current/sql-createindex.html) · [Error Codes](https://www.postgresql.org/docs/current/errcodes-appendix.html) · [Transaction Isolation](https://www.postgresql.org/docs/current/transaction-iso.html) · [SET TRANSACTION](https://www.postgresql.org/docs/current/sql-set-transaction.html)
- M. Nygard, [Documenting Architecture Decisions](http://thinkrelevance.com/blog/2011/11/15/documenting-architecture-decisions) (2011).
- [Architecture Decision Records](https://architecture-decision-record.github.io/) · Microsoft Azure Well-Architected, [Maintain an architecture decision record](https://learn.microsoft.com/en-us/azure/well-architected/architect-role/architecture-decision-record)
- SEI, [Quality attribute scenarios (CMU/SEI-2004-TN-022)](https://apps.dtic.mil/sti/pdfs/ADA443487.pdf) and L. Bass, P. Clements, R. Kazman, *Software Architecture in Practice*, chapter on quality attribute scenarios.
- SEI (CMU), [ATAM](https://www.sei.cmu.edu/library/the-architecture-tradeoff-analysis-method/) and [Quality Attributes](https://www.sei.cmu.edu/library/quality-attributes/)
- NASA SWEHB, [Architectural Drivers](https://swehb.nasa.gov/pages/viewpage.action?pageId=34833036)
- AWS Well-Architected, [Choose how to segment your workload](https://docs.aws.amazon.com/wellarchitected/latest/framework/rel03-bp01.html)
