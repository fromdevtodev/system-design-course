# 07 · How Would You Design Uber?

> [![YouTube](https://img.shields.io/badge/-YouTube-FF0000?style=flat-square&logo=youtube&logoColor=white)](https://www.youtube.com/watch?v={{YOUTUBE_VIDEO_ID}}) Written chapter for the video **How Would You Design Uber?** — *System Design: From Developer to Software Architect*, by From Dev to Dev.
> It follows the video in the same order, with more detail, extra diagrams and code you can run.
> Previous: [06 · How Does Netflix Handle Millions of Viewers?](../06-designing-netflix/README.md) · Next: [08 · How Would You Build WhatsApp?](../08-designing-whatsapp/README.md)

> **Disclaimer.** This is an *illustrative design* for a ride-hailing service with requirements similar to a very large one. It does **not** describe the private architecture of any real company, and the name in the title is only a hook. **Northside Rides** is a fictional service. Every number is an assumption to reason with, not a measurement. The only statement attributed to a real company (its public description of the H3 grid) comes from its own blog, is marked as such and is dated in the references.

## What you will take away

- Why finding the nearest driver is **not** "sort every driver by distance", and what to do instead.
- How a **spatial index** works: cells, the eight neighbours, the edge problem, and why the cell size must be at least the search radius.
- How **matching** works as a loop: offer, timeout, next candidate.
- A **trip state machine** and the invariant behind it: *one driver, one active trip*.
- How to prevent a **double assignment** with one atomic step (a conditional `UPDATE`), shown on a real database.
- **Polling versus a persistent connection**, and what a **heartbeat** is for.
- The mandatory failure: the driver accepts and then disappears.

## Contents

1. The request
2. What matching needs
3. What success means
4. The simplest design, and where it breaks
5. Location ingestion
6. Spatial indexing
7. Matching
8. The trip state machine
9. The real-time channel
10. Failure cases
11. Decide and record
12. Check yourself
13. The code, explained
14. References

## 1. The request

A passenger opens the app and asks for a ride. Within a few seconds a nearby driver should have received an offer. The question for this chapter: **how do you find a good driver fast, when 100 000 of them are moving at the same time?**

The idea in one sentence: *keep the latest position of every driver in memory, organised by area, so a request looks at a few cells instead of at everyone.*

## 2. What matching needs

Four capabilities, in this order:

1. **Know where the drivers are**, recently (positions arrive all the time).
2. **Find the ones near a point**, quickly.
3. **Offer the trip** to one driver at a time and handle a "no" or silence.
4. **Never promise one driver to two passengers.**

Everything else (prices, maps, arrival estimates, payments) is out of scope here.

## 3. What success means

Illustrative targets for Northside Rides:

| Quantity | Assumption |
|---|---|
| Active drivers in one city | 100 000 |
| Position report | one every 4 s per driver |
| Write rate | 100 000 / 4 s = **25 000 writes per second** |
| Time to accept an offer | 15 s |
| A position counts as fresh for | 10 s |
| First offer reaches a driver in | under 3 s |

The write rate is the number that shapes the design: it is large, constant and **only the latest value matters**.

## 4. The simplest design, and where it breaks

The simplest design: a `driver` table with `latitude` and `longitude`; every report is an `UPDATE`; every request computes the distance to **every** driver and sorts.

It breaks in three places:

- **Writes.** 25 000 durable writes per second, to overwrite values nobody will read in ten seconds.
- **Reads.** Each request examines every driver. 100 000 distance computations per request, repeated for every request in the city.
- **History in the hot path.** Keeping every old position next to the live one makes the table grow without bound and slows both of the above.

## 5. Location ingestion

A position is **ephemeral**: the new one replaces the old one, and an old one is worthless for matching. So the live position lives **in memory**, one entry per driver, with a time to live. If a driver goes quiet, the entry expires and the driver stops being a candidate. A sample of positions can be written to durable history, **off the critical path**, for trips, support and analytics.

```mermaid
flowchart LR
  A[Driver app] -->|position every 4 s| G[Gateway]
  G -->|check sender| E[(Position entry<br/>one per driver, in memory)]
  G -->|move to cell| X[(Cell index<br/>in memory)]
  E -.->|time to live| EXP[Expires when quiet]
  E -.->|a sample| H[(Durable history<br/>off the critical path)]
```

The gateway checks who is sending, moves the driver to the right cell (section 6) and overwrites the entry. This is `DriverIndex.update` in the code.

## 6. Spatial indexing

### Cells

Divide the map into a grid of cells and keep, for each cell, the drivers inside it. A search then reads the passenger's cell **and its eight neighbours**, and nothing else.

```mermaid
flowchart TB
  subgraph R1[ ]
    direction LR
    C1[C2] --- D1[D2] --- E1[E2]
  end
  subgraph R2[ ]
    direction LR
    C2[C3] --- D2[D3 · passenger] --- E2[E3]
  end
  subgraph R3[ ]
    direction LR
    C3[C4] --- D3[D4] --- E3[E4]
  end
  R1 --- R2 --- R3
  D2 ==> Q[Search reads these nine cells only]
  style D2 fill:#FFE7DD,stroke:#FF6B0F,stroke-width:3px
```

### Geohash as one way to name cells

A geohash encodes a position as a short string; a longer string names a smaller cell inside the bigger one. Two properties matter:

- **A long shared prefix means "close". The reverse is not true.** Two points a few metres apart on either side of a cell edge can have very different prefixes. This is the *edge problem*, and the reason a search must read the neighbours too (`GeohashTest` has a case for it).
- **Precision sets the cell size.** In the code, precision 6 gives cells of roughly 600 m by 1 200 m at the equator (the exact size depends on latitude).

### The cell must be at least as large as the search radius

Nine cells only cover the radius if one cell side is **not smaller than the radius**. With a 1 000 m radius and 600 m cells, a driver 900 m away could sit outside the nine cells and be missed. `DriverIndex.nearby` refuses such a request (and a test checks it). In the simulation we use a 500 m radius.

### Density: a fixed grid is not enough

A fixed grid has the same cell size in a quiet suburb and in a stadium car park. Dense areas put thousands of drivers in one cell; sparse areas waste lookups. The usual answers are **hierarchical** structures: a quadtree that splits crowded cells, or a grid with several resolutions. As a *public example*: Uber's engineering blog (27 June 2018) describes **H3**, an open-source hexagonal hierarchical grid with 16 resolutions, and says it uses it for pricing and dispatch analysis. We cite it as an example of the idea, not as a description of how any system dispatches today. Another example of an off-the-shelf implementation is the Redis `GEOADD` / `GEOSEARCH` commands (available since Redis 6.2.0); the code in this chapter does **not** use Redis.

### What it buys

The simulation (section 13) builds 100 000 drivers in an invented city and asks for the five nearest within 500 m:

| Method | Drivers examined | Time (this machine, one run) |
|---|---|---|
| Scan everyone | 100 000 | about 19 ms |
| Nine cells | 723 | about 0.4 ms |

Both return the **same five drivers** (the program checks it). The times depend on the machine; the 138× difference in drivers examined is what carries the lesson.

## 7. Matching

Matching is a loop, not a lookup:

1. Ask the index for candidates near the passenger, **nearest first**.
2. Take the next candidate and try to **claim** it (section 8).
3. If the claim won, send the offer and wait up to 15 s.
4. On accept, done. On refusal, silence or a lost claim, go to the next candidate.

```mermaid
sequenceDiagram
  participant P as Passenger
  participant M as Matching service
  participant I as Cell index
  participant C as Driver claims
  participant D as Driver phone
  P->>M: request ride
  M->>I: nearby(point, radius)
  I-->>M: candidates, nearest first
  loop next candidate until someone accepts
    M->>C: claim(driver, trip)
    alt claim won
      M->>D: offer (15 s to accept)
      D-->>M: accept
    else already taken
      Note over M: go to the next candidate
    end
  end
  M-->>P: driver found
```

Note the order: **claim first, then offer.** Offering first and checking later would promise the driver to two passengers at once.

## 8. The trip state machine

A trip is a sequence of states. Writing them down turns "what can happen?" into a short list.

```mermaid
stateDiagram-v2
  [*] --> Requested
  Requested --> Offered
  Offered --> Offered: next candidate
  Offered --> Accepted
  Offered --> Expired
  Accepted --> Arriving
  Accepted --> Requested: assignment expired
  Arriving --> InProgress
  Arriving --> Requested: assignment expired
  InProgress --> Completed
  Requested --> Cancelled
  Offered --> Cancelled
  Accepted --> Cancelled
  Arriving --> Cancelled
  Completed --> [*]
  Cancelled --> [*]
  Expired --> [*]
```

Rules:

- Each arrow is the **only** legal move; everything else is refused (`TripTest.forbiddenMovesAreRefused`).
- `Completed`, `Cancelled` and `Expired` are final.
- An assignment that expires (the driver vanishes) sends the trip **back to `Requested`**, so the search continues.

### The invariant: one driver, one active trip

The state of the driver lives **next to the driver**. The wrong way to claim is "read the state, check it is free, write it":

```text
A: reads FREE      B: reads FREE
A: writes RESERVED B: writes RESERVED     <- two trips hold the same driver
```

The right way makes the check and the change **one atomic step**:

```sql
UPDATE driver
   SET state = 'RESERVED', trip_id = :trip
 WHERE id = :driver AND state = 'FREE';
```

The number of rows changed tells you who won: 1 means yours, 0 means someone else got there first, so you go to the next candidate.

```mermaid
sequenceDiagram
  participant A as Request A
  participant DB as Driver row
  participant B as Request B
  Note over DB: state = FREE
  A->>DB: UPDATE ... SET RESERVED WHERE state = 'FREE'
  B->>DB: UPDATE ... SET RESERVED WHERE state = 'FREE'
  DB-->>A: 1 row changed (won)
  DB-->>B: 0 rows changed (lost)
  Note over B: go to the next candidate
```

`sql/race.sh` runs both versions against a real PostgreSQL with a one-second gap between "check" and "change" so the race always happens. The real output:

```text
== 1. naive: read the state, then write it (a one second gap between the two steps) ==
promises for driver-42: 2   <- the same driver promised to two trips

== 2. conditional UPDATE: the database decides ==
trip-A got the driver
trip-B lost: next candidate
driver-42 is held by: trip-A
```

The in-memory equivalent in Java is `ConcurrentHashMap.replace(key, expected, new)`, a compare-and-set (`DriverClaims.claim`). `DriverClaimsTest` shows the same thing with threads: the naive version promises twice, the atomic one has exactly one winner.

## 9. The real-time channel

Both phones need news quickly: the driver needs the offer, the passenger needs "driver found" and the moving car.

| Option | How it works | Cost |
|---|---|---|
| Polling | The app asks every few seconds | Simple and robust, but latency is up to one interval and most answers are "nothing new" |
| Persistent connection | The server pushes over one open connection, for example a WebSocket | Fast, but the server holds a connection per phone and must detect dead ones |

WebSocket is defined in RFC 6455 (December 2011, Standards Track): an HTTP handshake, then messages in both directions over one TCP connection. It is an *example*; long polling or server-sent events are also possible. A persistent channel creates the next problem: **how do you know the other end is still there?** Mobile connections die silently (a tunnel, a lift). That is what a heartbeat answers.

```mermaid
flowchart LR
  DP[Driver phones] --> GW[Gateway]
  GW --> IDX[(Cell index · memory)]
  PP[Passenger phone] --> MS[Matching service]
  MS --> IDX
  MS --> CL[(Driver claims)]
  MS --> TS[Trip service · state]
  TS --> RT[Real-time channel]
  RT --> DP
  RT --> PP
```

The architecture so far: drivers talk to a gateway that updates the index; the matching service reads the index and claims drivers; the trip service owns the state and pushes changes through the real-time channel.

## 10. Failure cases

**The mandatory one: the driver accepts the trip and then loses the connection.**

Without a rule, the passenger waits for a car that is never coming. With a rule:

1. The driver phone sends a **heartbeat** every few seconds (an application-level message; a WebSocket Ping can serve as keepalive, RFC 6455 section 5.5.2).
2. The server remembers the time of the last beat. If none arrives for longer than a limit, the driver is considered lost (`HeartbeatMonitor`).
3. The assignment **expires**: the driver is released, the trip goes back to `Requested`, the passenger is told "finding another car", and the search starts again with the next candidate.

```mermaid
sequenceDiagram
  participant P as Passenger
  participant S as Server
  participant D as Driver phone
  D->>S: accept trip
  S-->>P: driver on the way
  loop every few seconds
    D->>S: heartbeat
  end
  Note over D: tunnel: connection lost
  Note over S: no heartbeat for longer than the limit
  S->>S: expire the assignment, release the driver
  S-->>P: finding another car
  S->>S: search again with the next candidate
```

**What this does not solve.** If the trip is already `InProgress` and the connection drops, expiring the assignment would be wrong: the passenger is in the car. That trip is **kept** and *reconciled later* from the phone's own record when it reconnects (`TripTest.aTripAlreadyInProgressIsKeptAndReconciledLater`). The limit is a trade-off: too short and a tunnel cancels good trips; too long and the passenger waits.

Other cases worth a line each: every candidate refuses (widen the radius or tell the passenger honestly), the passenger cancels during the offer (release the claim), a stale position (excluded by the freshness limit), and a crowded cell (section 6).

## 11. Decide and record

Trade-offs we compared:

| Decision | Option A | Option B | What decides |
|---|---|---|---|
| Spatial index | Fixed grid of cells | Hierarchical (quadtree, multi-resolution) | Simplicity against uneven density |
| Channel | Polling | Persistent connection | Simplicity and robustness against latency and push |
| Claim | Check then write | One conditional update | Correctness (only the second is safe) |
| Positions | Durable on every report | Memory plus sampled history | 25 000 writes per second of data nobody re-reads |

**ADR-001 · Keep live positions in an in-memory cell index and claim drivers atomically**

- **Context.** 100 000 moving drivers, a position every 4 s, offers within seconds, and a strict rule that one driver has one active trip.
- **Decision.** Latest position per driver in memory with expiry; search over a cell and its eight neighbours; nearest-first matching loop; an atomic claim before every offer; heartbeat to expire silent assignments; history sampled off the hot path.
- **Consequences.** (+) A request examines hundreds of drivers, not all of them; no double assignments. (−) A single-cell-size grid copes badly with uneven density; memory state must be rebuilt or replicated after a restart; a lost trip in progress needs reconciliation.
- **Revisit when.** Density varies a lot inside one city (move to a hierarchical index); the index no longer fits one node (partition it by region); matching must optimise across many requests at once instead of one at a time.

## 12. Check yourself

1. Why is "sort every driver by distance" a bad design at this scale? Use the numbers of section 3.
2. Why does a position live in memory with a time to live, instead of a durable table?
3. A shared geohash prefix means two points are close. Is the reverse true? Why does that matter?
4. A 1 000 m search over 600 m cells: what goes wrong?
5. Why claim the driver **before** sending the offer?
6. What does a conditional `UPDATE` tell you through the number of rows changed?
7. A driver accepts, then the connection drops. What happens? What if the trip is already in progress?

<details>
<summary>Answers</summary>

1. 25 000 writes per second would be durable writes of values that expire in seconds, and every request would compute 100 000 distances.
2. Only the latest value matters and an old one is worthless; memory is fast and the expiry removes drivers who went quiet. A sample can go to history elsewhere.
3. No. Two points on either side of a cell edge can have different prefixes. That is why the search reads the eight neighbours too.
4. Nine cells no longer cover the radius, so a driver 900 m away can be outside them and be missed. The cell side must be at least the radius.
5. Offering first allows two passengers to be promised the same driver; the claim is the single point that decides.
6. 1 means this request won the driver; 0 means another request already took it, so move to the next candidate.
7. No heartbeat for longer than the limit expires the assignment; the driver is released and the trip returns to `Requested`. If the trip is in progress it is kept and reconciled later.

</details>

## 13. The code, explained

```text
code/
├─ pom.xml                Java 21, Spring Boot 4.1.3 parent (tests only)
├─ docker-compose.yml     PostgreSQL for the race test (NOT run)
├─ sql/
│  ├─ 01-schema.sql       one driver row with a state
│  └─ race.sh             naive claim vs conditional UPDATE, two sessions
└─ src/
   ├─ main/java/.../rides/{Haversine, Geohash, Candidate, DriverIndex, TripState,
   │                       DriverClaims, HeartbeatMonitor, Trip, Simulation}.java
   └─ test/java/.../rides/{GeohashTest, DriverIndexTest, DriverClaimsTest, TripTest}.java
```

### The index: `Geohash` and `DriverIndex`

`Geohash` encodes, decodes cell bounds and lists the eight neighbours (wrapping at the date line). `DriverIndex` keeps one entry per driver and a map from cell to drivers. `update` moves a driver between cells, `expireOlderThan` drops quiet ones and `nearby(lat, lon, radius, now, maxAge, limit)` reads nine cells, filters by true distance (`Haversine`) and freshness, and returns the nearest first. `nearbyByScanningEveryone` is the slow baseline used for comparison.

### Run the simulation

```bash
cd code
mvn -q compile
java -cp target/classes com.fromdevtodev.northside.rides.Simulation
```

Real output (compiled with plain `javac`, one run, times vary):

```text
drivers in the index: 100000 (ingested 105000 positions in 151 ms)
geohash precision 6, search radius 500 m, freshness limit 10 s
scan everyone : examined 100,000 drivers, 19,405 microseconds, found 5
cell + 8 around: examined     723 drivers,    400 microseconds, found 5
same answer: true
```

Precision 5 gives larger cells and examines 23 767 drivers: a coarser grid brings the search back towards the scan. In this invented city 5 000 drivers have stale positions and are excluded.

### Claims, trip and heartbeat

`DriverClaims` has `claimNaively` (check, gap, write) and `claim` (compare-and-set) so the tests can show the race. `Trip` applies the state machine of section 8 and uses `HeartbeatMonitor` to expire silent assignments. Time is passed in as a parameter, so tests do not sleep.

### The race on a real database

```bash
cd code
docker compose up -d
./sql/race.sh
```

### Run the tests

```bash
cd code
mvn test
```

### What was and was not run

- The Java classes and their **19 tests** were compiled and run with plain `javac` and a minimal stand-in for JUnit. **`mvn test` with Spring Boot 4.1.3 was not run** in the environment where this chapter was written.
- `sql/race.sh` was run for real against **PostgreSQL 16** installed directly, **not** through Docker. `docker-compose.yml` was **not** run.
- The simulation was run once; its timings are an illustration.
- No WebSocket server was built: section 9 is explained, not implemented.

### What this project leaves out

Real maps and road distance, arrival estimates, pricing, a network layer, persistence and recovery of the in-memory index, partitioning across nodes, and matching that optimises several requests together.

## 14. References

- Uber Engineering, I. Brodsky, *H3: Uber's Hexagonal Hierarchical Spatial Index*, 27 June 2018. The company's own description; used only as a public example of a hierarchical grid, not as a description of how dispatch works today.
- *Geohash*, Wikipedia. A public-domain encoding invented by G. Niemeyer in 2008.
- Redis documentation, *GEOSEARCH*. An example implementation of radius search; not used in the code.
- I. Fette, A. Melnikov, *The WebSocket Protocol*, RFC 6455, December 2011. Standards Track. Section 5.5.2 describes Ping as keepalive.
- PostgreSQL documentation, *Transaction Isolation* (Read Committed). Basis for the conditional `UPDATE`.

The sources were read on 5 December 2026. Everything about the cell index, matching loop, state machine, heartbeat limit and trade-offs is a design decision presented with its costs, not a fact taken from a source. Nothing here describes any real company's internal systems beyond what that company states publicly and is cited above. Northside Rides is fictional and every number is illustrative.
