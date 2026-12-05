# 04 · How to Choose the Right Database

> [![YouTube](https://img.shields.io/badge/-YouTube-FF0000?style=flat-square&logo=youtube&logoColor=white)](https://www.youtube.com/watch?v={{YOUTUBE_VIDEO_ID}}) Written chapter for the video **How to Choose the Right Database** — *System Design: From Developer to Software Architect*, by From Dev to Dev.
> It follows the video in the same order, with more detail, extra diagrams and the code.
> Previous: [03 · What Happens When Millions of Users Hit Your API?](../03-scaling-an-api/README.md) · Next: [05 · How Would You Design Amazon?](../05-designing-amazon/README.md)

**Northside Clinic** is a fictional clinic used as a running example. It is not a real company, and nothing here describes any real company's architecture. **Every number in this chapter is illustrative**: about 2 million bookings a year, 50 000 patients, 200 doctors. They are assumptions to reason with, not measurements. The two timings in the failure section were measured once, on synthetic data in a small sandbox, and are shown only to make the *shape* of the change visible. Yours will differ.

## What you will take away

- Why you choose storage from the **access patterns**, not from the technology.
- How a B-tree index bounds the work of a query, and what it costs.
- How to read `EXPLAIN` and `EXPLAIN ANALYZE` before deciding that "the database is slow".
- How to test the design against a failure: a new query with no index.
- What document, key-value, wide-column and search stores are good at, and the price of running more than one store.
- How to record the decision and the signals that would reopen it.

## Contents

1. The debate
2. Access patterns first
3. What success means
4. The simplest design
5. Where it breaks
6. How an index works
7. Reading a query plan
8. A failure: a query with no index
9. Other families, one example each
10. Decide and record
11. Check yourself
12. The code, explained
13. References

---

## 1. The debate

Northside needs to find bookings by patient, by doctor and by date range. Someone in the meeting says: "Use a NoSQL database, because it scales." Someone else says: "We always used SQL." Both sentences start from a technology. Neither starts from a question.

**The idea in one sentence: access patterns first; then the engine.** The method is the one from the first chapter: understand what you need to improve, build the simplest design, find where it breaks, compare trade-offs, test a failure, and record the decision.

## 2. Access patterns first

An *access pattern* is a question the system must answer, with how often and how fast. Northside has three:

| | Pattern | Shape |
|---|---|---|
| P1 | The bookings of one patient, newest first | read, by patient, ordered |
| P2 | The bookings of one doctor in a date range | read, by doctor, range |
| P3 | Create a booking, never double-booking a slot | write, must be strongly consistent |

Two things to notice. Reads are far more frequent than writes (people look at their bookings more often than they make one), and P3 cannot be "eventually right": two patients must never get the same slot. The patterns tell us what the data store must be good at. A technology name tells us nothing until we compare it with this list.

## 3. What success means

We do not need infinite scale; we need to meet requirements. For Northside (illustrative): about 2 million bookings a year, strong consistency for P3, queries known in advance, and answers fast enough that a screen feels immediate. Writing these down turns "it must scale" into numbers we can check.

A quick sizing: 2 million bookings a year is about 5 500 a day, or well under one per second on average. Writes are not the problem. The problem is that the table keeps growing, and every year the same question must search a larger table.

## 4. The simplest design

Start with the simplest thing that satisfies the requirements: a **relational database with a normalized schema**.

```mermaid
erDiagram
  PATIENT ||--o{ BOOKING : makes
  DOCTOR ||--o{ SLOT : offers
  SLOT ||--o| BOOKING : "taken by (UNIQUE slot_id)"
  PATIENT {
    bigint id PK
    text name
  }
  DOCTOR {
    bigint id PK
    text name
  }
  SLOT {
    bigint id PK
    bigint doctor_id FK
    timestamptz starts_at
  }
  BOOKING {
    bigint id PK
    bigint patient_id FK
    bigint slot_id FK "UNIQUE"
    text reason
    timestamptz created_at
  }
```

- Each fact lives in **one place**. A patient's name is in `patient`, not copied into every booking.
- Foreign keys make the database refuse a booking for a patient that does not exist.
- `UNIQUE (slot_id)` on `booking` answers P3 *inside the database*: a second booking for the same slot is rejected atomically, even if two requests arrive at the same instant. We do not check "is the slot free?" and then insert, because two requests could both pass the check.
- A **transaction** groups several statements so they all succeed or none does.

For writes this design fits very well. Note also what it does *not* have yet: nothing helps P1 or P2.

## 5. Where it breaks

Without an index, the database answers "the bookings of patient 12345" by reading **every row** and keeping those that match: a *sequential scan*. With a few hundred rows in development this is instant. With millions in production, every search reads the whole table, and the work grows with the table, not with the answer. The query that took a blink in development now takes long enough to queue up other queries behind it.

```mermaid
flowchart LR
  Q["SELECT ... WHERE doctor_id = 7<br/>AND starts_at BETWEEN a AND b"]
  Q --> S["Seq Scan<br/>reads every row of the table"]
  Q --> I["Index Scan on (doctor_id, starts_at)<br/>walks the tree, then neighbouring leaves"]
  S --> SR["work grows with table size"]
  I --> IR["work grows with the rows returned"]
  style I fill:#E3F7E9,stroke:#1E9E57
  style S fill:#FDE3E3,stroke:#D64545
```

## 6. How an index works

An index is a second, sorted structure that points into the table. The default index type in PostgreSQL is a **B-tree**.

```mermaid
flowchart TB
  R["Root page<br/>keys: 40 | 80"] --> B1["Branch<br/>keys: 10 | 25"]
  R --> B2["Branch<br/>keys: 50 | 65"]
  R --> B3["Branch<br/>keys: 90 | 95"]
  B2 --> L1["Leaf: 41..50"]
  B2 --> L2["Leaf: 51..65"]
  B2 --> L3["Leaf: 66..79"]
  L1 -.->|"leaves are linked in order: ranges read neighbours"| L2
  L2 -.-> L3
  style R fill:#FFE4D6,stroke:#FF6B0F
  style B2 fill:#FFE4D6,stroke:#FF6B0F
  style L2 fill:#FFE4D6,stroke:#FF6B0F
```

- It is **balanced**: every leaf is at the same distance from the root.
- It is **wide and shallow**: each page holds many keys, so even with millions of entries the tree is only about four or five levels deep. A lookup reads one page per level, not the whole table.
- The leaves are **linked in sorted order**, so a range ("from March 1 to March 7") finds the first entry and then reads its neighbours.
- In a **multicolumn index** the column order matters. `(doctor_id, starts_at)` serves "this doctor, in this range" very well, because the equality column comes first and the range column second. The same index is much less useful for "all doctors at 9:00".
- An index is **not free**: every insert, update or delete must also maintain it, and it takes space. More indexes mean faster reads and slower writes.

For Northside:

```sql
CREATE INDEX booking_patient_created_idx ON booking (patient_id, created_at DESC);   -- P1
CREATE UNIQUE INDEX slot_doctor_starts_idx ON slot (doctor_id, starts_at);           -- P2
```

## 7. Reading a query plan

Do not guess why a query is slow; ask the database what it plans to do.

- `EXPLAIN` shows the plan the database chose and its *estimated* costs. The cost units are arbitrary, not milliseconds.
- `EXPLAIN ANALYZE` **runs the query** and adds the real row counts and times.
- In the plan, look for `Seq Scan` (reading everything) versus `Index Scan` or `Bitmap Index Scan` (using an index).

**A warning.** Because `EXPLAIN ANALYZE` really executes the statement, an `UPDATE` or a `DELETE` really changes the data. If you need to analyze a write, wrap it in a transaction and roll back:

```sql
BEGIN;
EXPLAIN ANALYZE UPDATE booking SET reason = 'checkup' WHERE patient_id = 12345;
ROLLBACK;
```

Make it a habit: before you decide that the database is slow, read the plan. Two questions: is it scanning the whole table? Is there an index it could use but does not?

## 8. A failure: a query with no index

**Trigger.** A new feature ships: search bookings by the reason for the visit. Nobody created an index on `reason`.

**What happens.** In development, with a few hundred rows, the search is perfect. In production, with millions, every search scans the whole table. Latency rises, the database processor is busy, other queries wait behind these ones, and one missing index slows down the whole clinic.

**Detection.** Two tools. The **slow query log** records every statement slower than a threshold we choose (in PostgreSQL, `log_min_duration_statement`). Then `EXPLAIN` on those queries shows the cause in seconds: a sequential scan on a large table.

**Mitigation.** Create the index, but carefully. A plain `CREATE INDEX` blocks writes to the table while it runs, and on a busy table nobody can book anything. `CREATE INDEX CONCURRENTLY` does not block inserts, updates or deletes. It has rules: it takes longer (it scans the table twice and waits for running transactions), it cannot run inside a transaction block, and if it fails it leaves an `INVALID` index that you must drop and retry. A slower build is a fair price for no downtime.

Then protect yourself from the next surprise with **limits**: a maximum number of rows per query, a statement timeout so no query runs forever, and pagination on every screen that lists data.

**Residual risk.** Indexes cost write time and space. An index nobody uses is cost without benefit: create the ones that serve real queries and review them from time to time.

Measured once on the synthetic data of this chapter (2 million bookings, PostgreSQL 16, a small sandbox; *illustrative*): the search for a rare reason took about 58 ms with a parallel sequential scan and about 0.3 ms with the index; the bookings of one patient went from about 50 ms to about 0.15 ms. The absolute numbers mean little; the ratio and the plan shape are the point. Also try the same search for a *common* reason: the planner may keep scanning, because an index only helps when it is selective.

## 9. Other families, one example each

When does relational stop being enough? Other families make a different bet. We use **one example of each, only to understand the bet**, not to recommend a product.

| Family | Example | The bet | The price |
|---|---|---|---|
| Document | MongoDB | One booking and everything the screen needs, stored together: one read, one atomic write | The same patient name now lives in many documents; when it changes, many documents change. We traded integrity and joins for locality. |
| Key-value | Redis | Ask for a value by its key, very fast: a session, a counter, a cached answer | You can only ask for what you can name by key. "Bookings between two dates" is not what it is for. |
| Wide column | Cassandra | One table per query (`table_by_patient`, `table_by_doctor`), so reads are fast | The same data is copied, and you must plan every query in advance. |
| Search | Elasticsearch | An **inverted index**: for each word, the list of documents that contain it. It cleans the text and ranks by relevance | Something a B-tree does not do well, at the price of a second store to keep in sync. |
| Graph | (mention) | Questions about connections: who is connected to whom, through how many steps | Northside has no such question, so we leave it here. |

### The "NoSQL scales" myth

"Use NoSQL because it scales" is a slogan. Scaling comes from **how the data is organized and accessed**, not from the label on the box. Each family is fast for the questions it was designed for, and awkward for the others. Without a reason taken from the access patterns, the sentence is only a slogan.

### Two stores: the cost of keeping them in sync

Suppose Northside adds a search engine for free-text search of reasons.

```mermaid
sequenceDiagram
  participant App as Application
  participant DB as Relational database
  participant S as Search engine
  App->>DB: write booking (transaction commits)
  App-xS: write the same booking (fails)
  Note over DB,S: the two stores now disagree
  App->>App: detect the difference (reconcile job)
  App->>S: repair: re-index from the source of truth
```

Every booking is now written to two places, and **every write must reach both**. If the second write fails, the stores disagree, and we need a way to detect the difference and repair it. That is the real cost of two stores. Polyglot persistence (several stores, each for what it does best) can be the right design, but each store is one more thing to run, secure, back up, monitor and learn. The cost is operational, and it appears long after the first demo.

### How far does relational go?

Further than people expect. With the right indexes and one well-run server, millions of rows and thousands of requests are within reach. When it is no longer enough, the next steps are ways to grow: copies for reading, which is a later video. Many systems never need to leave.

## 10. Decide and record

```mermaid
flowchart TB
  A["1. List the access patterns<br/>reads, writes, ranges, text, connections"] --> B["2. Check what each one needs<br/>consistency, ordering, volume"]
  B --> C["3. Try the simplest store<br/>relational, with the right indexes"]
  C --> D["4. Read the plan<br/>EXPLAIN ANALYZE on realistic data"]
  D --> E{"Does a pattern still<br/>ask for more?"}
  E -- no --> F["Keep it, and record the decision (ADR)"]
  E -- yes --> G["Add or change one store<br/>for that pattern only"]
  G --> H["Accept the cost: sync, operate, learn"]
  H --> F
```

| Decision | Option A | Option B | We choose |
|---|---|---|---|
| Model | Relational: integrity, joins, flexible questions | Document: locality, a flexible shape | Relational, because facts are shared between many things (patients, doctors, slots) and must stay consistent |
| Search | An index in the database: one store, one truth | A search engine: relevance and free text, double maintenance | The index, until the question demands more |
| Indexes | More: faster reads | Fewer: faster writes, less space | A small number of well-chosen indexes. At Northside reads outnumber writes by a wide margin |

Choose a document model when you almost always read and write one whole aggregate. Choose relational when facts are shared and must stay consistent.

**The record (ADR-001):**

- **Title:** Use a relational database with indexes for bookings.
- **Context:** about 2 million bookings a year (illustrative), strong consistency, known queries.
- **Decision:** a normalized schema, an index on `(doctor_id, starts_at)` and on `(patient_id, created_at)`, indexes created `CONCURRENTLY`.
- **Consequences:** slower writes; review unused indexes from time to time.

**Revisit when:** free-text search becomes a core feature; a pattern needs more (for example whole documents at very high volume); or writes outgrow one server, which is the replication video.

**The method, again:** understand what to improve; build the simplest design; find where it breaks; compare trade-offs; test a failure; record the decision.

So, how do you choose the right database? **You do not start with the database. You start with the questions, and then look for the cheapest way to answer them well.**

## 11. Check yourself

1. Write the access patterns of an online library where members borrow books. Which one needs strong consistency?
2. A table has 10 million rows. Why does a sequential scan get slower as the table grows, while a B-tree lookup barely does?
3. You have an index on `(doctor_id, starts_at)`. Does it help the query "all doctors at 9:00"? Why or why not?
4. Why is `EXPLAIN ANALYZE` on a `DELETE` dangerous? What do you do about it?
5. Why would you build an index with `CONCURRENTLY` on a busy table, and what are two rules that come with it?
6. Give one cost of adding a search engine next to the relational database.

<details>
<summary>Answers</summary>

1. For example: the books a member has borrowed (read, by member); the copies of a book that are available (read, by book); borrow a copy without two members getting the same one (write). The last one needs strong consistency.
2. The scan reads every row, so its work grows with the table. A B-tree reads one page per level, and the depth grows very slowly (about four or five levels for millions of entries).
3. Very little. The index is ordered by `doctor_id` first, so without a condition on that column the database cannot narrow the part of the index to read. A different index, with `starts_at` first, would serve that question.
4. Because it really executes the delete. Wrap it in `BEGIN ... ROLLBACK`, or test on a safe copy.
5. So inserts, updates and deletes are not blocked while the index builds. It takes longer (two scans of the table), it cannot run inside a transaction block, and a failure leaves an `INVALID` index to drop and retry.
6. Every write must reach both stores, so you need to detect and repair differences, and you have one more system to run, secure, back up and monitor.

</details>

## 12. The code, explained

The project in [`code/`](code) has two parts: **SQL scripts you run against PostgreSQL** (the heart of the chapter) and a small **Java 21 / Spring Boot 4** application that exposes the three access patterns.

### Layout

```text
code/
├─ docker-compose.yml              PostgreSQL 17 with the schema and ~2 million synthetic bookings
├─ sql/
│  ├─ 01-schema.sql                tables, keys, UNIQUE (slot_id)
│  ├─ 02-seed.sql                  synthetic data (illustrative sizes)
│  ├─ 03-explain-before.sql        P1 and P2 without indexes
│  ├─ 04-index.sql                 the two indexes
│  ├─ 05-explain-after.sql         P1 and P2 again, and a write inside BEGIN ... ROLLBACK
│  └─ 06-failure-concurrently.sql  the search by reason, CREATE INDEX CONCURRENTLY, invalid-index check
├─ pom.xml                         Spring Boot 4.1.3, Java 21
└─ src/
   ├─ main/java/.../booking/       BookingRepository (P1, P2, P3), BookingController, SlotTakenException
   ├─ main/java/.../limits/        QueryLimits: page size, offset and date-range limits
   └─ test/java/.../               QueryLimitsTest (plain JUnit), BookingRepositoryIT (Testcontainers)
```

### Run the experiment

```bash
cd code
docker compose up -d
docker compose logs -f db            # wait for "ready to accept connections"; loading takes a minute or two
docker compose exec db psql -U northside -d northside -f /scripts/03-explain-before.sql
docker compose exec db psql -U northside -d northside -f /scripts/04-index.sql
docker compose exec db psql -U northside -d northside -f /scripts/05-explain-after.sql
docker compose exec db psql -U northside -d northside -f /scripts/06-failure-concurrently.sql
```

Compare the `Seq Scan` and `Index Scan` nodes and the `Execution Time` line before and after. Your timings will differ from the ones in this chapter; the shape of the plan should not. Run `CREATE INDEX CONCURRENTLY` once inside `BEGIN; ... COMMIT;` to see the error that the rules predict.

### P3 without a race

`BookingRepository.create` does not look for a free slot first. It inserts, and lets `UNIQUE (slot_id)` decide. A `DuplicateKeyException` becomes `SlotTakenException`, which the controller maps to `409 Conflict`. Two requests for the same slot at the same instant produce one booking and one conflict.

### Limits as code

`QueryLimits` clamps the page size (default 20, maximum 100), forbids negative offsets and rejects date ranges longer than 31 days. The application also sets `statement_timeout` to 2 seconds for each connection. All of these values are illustrative defaults.

### Run the tests

```bash
mvn test
```

`QueryLimitsTest` needs nothing else. `BookingRepositoryIT` starts a real PostgreSQL with Testcontainers and therefore needs Docker running; it checks that the second booking for a slot is refused and that bookings come newest first. It checks behaviour, not speed: use the SQL scripts for that.

### What this project leaves out

Authentication, migrations (use a tool such as Flyway or Liquibase rather than a script), connection pool tuning, backups and replication, and any non-relational store. They are deliberately missing so the focus stays on the idea of this chapter.

## 13. References

- PostgreSQL documentation, *CREATE INDEX* (including the `CONCURRENTLY` rules) and *Using EXPLAIN*.
- PostgreSQL documentation, *Index Types* and *Multicolumn Indexes*.
- M. Winand, *Use The Index, Luke!*, chapter "The Tree": https://use-the-index-luke.com/sql/anatomy/the-tree
- MongoDB Manual, *Embedding vs References* (data modeling).
- Apache Cassandra documentation, *Data Modeling*.
- Elastic documentation, *How full-text search works*.
- Redis documentation, *Data types*.
- M. Kleppmann, *Designing Data-Intensive Applications*, chapters 2 and 3 (suggested reading; not re-read for this chapter).

The index-type page read for this chapter was the one for PostgreSQL 10; the behaviours cited are long-standing, but check the current documentation for your version. The claims about the "NoSQL scales" slogan, the cost of two stores and the transaction guarantees are presented as general engineering principles and are not tied to a single source. Northside Clinic is fictional, and all figures in this chapter are illustrative.
