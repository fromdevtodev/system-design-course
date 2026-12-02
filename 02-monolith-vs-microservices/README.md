# 02 · Monolith vs Microservices: How Do You Choose?

> [![YouTube](https://img.shields.io/badge/-YouTube-FF0000?style=flat-square&logo=youtube&logoColor=white)](https://www.youtube.com/watch?v={{YOUTUBE_VIDEO_ID}}) Written chapter for the video **Monolith vs Microservices: How Do You Choose?** — *System Design: From Developer to Software Architect*, by From Dev to Dev.
> It follows the video in the same order, with more detail, extra diagrams and the Java code.
> Previous: 01 · How to Think Like a Software Architect · Next: [03 · What Happens When Millions of Users Hit Your API?](../03-scaling-an-api/README.md)

**Northside Clinic** is a fictional clinic used as a running example. It is not a real company, and nothing here describes any real company's architecture. Every number in this chapter (three teams, a weekly release) is illustrative.

## What you will take away

- What a monolith, a modular monolith and microservices are, defined by the same three things: deployment, data and boundaries.
- Why "we need microservices" is not a requirement, and how to name the problem you are really solving.
- How to build a modular monolith whose boundaries are enforced by tests, in Java and Spring Boot.
- What a network call costs compared with a method call: time, failure, bytes and data.
- How to test a design against a failure, and how to record the decision and the signals that would reopen it.

## Contents

1. The problem
2. Three shapes
3. Name the problem
4. The simplest design: a modular monolith
5. Where it breaks
6. The cost of a network call
7. A failure
8. Compare, and decide
9. A decision map and the record
10. Common mistakes and exercises
11. The code, explained
12. References

---

## 1. The problem

Northside has grown. Three teams now work on the same booking application, and they keep stepping on each other. A change in one corner breaks something in another. Last Friday's weekly release failed, and nobody could say whose change broke it. Nobody is careless: the shared code has simply grown larger than the way the teams work on it.

In the planning meeting someone says it out loud: *"We need microservices."* Everyone nods, because it sounds like progress. But nobody has said which problem it would solve.

A good architect does not argue for the idea or against it. A good architect asks **what it is for**.

The question for this chapter is: *what concrete problem would splitting the system solve, and what new problems would it bring?* Those are two different lists, and a good decision needs both. Fashion is not a requirement.

We use the same method as in chapter 1, on a new decision:

1. Understand what you want to improve.
2. Start from the simplest design.
3. Find where it breaks, with evidence.
4. Compare the options as trade-offs.
5. Test them against a failure.
6. Record the decision.

The whole idea fits in one sentence. **Splitting a system turns calls inside a process into calls across a network. It only pays off when the autonomy you gain is worth more than the coordination you now pay for.** Everything else in this chapter is detail.

---

## 2. Three shapes

Three shapes are often confused, so we define each one by the same three things: how it is **deployed**, where its **data** lives, and where its **boundaries** are.

**A monolith** is one deployable unit. All the code ships together, usually with one database. That is not an insult: it is simple to run, simple to debug, and a call between two parts of the program is just a method call. The risk is that, without discipline, every part ends up depending on every other part.

**A modular monolith** is still one deployable unit and one database. Inside, the code is divided into modules with explicit boundaries. Each module exposes a small public interface and hides everything else. Other modules may use the interface, never the internals.

**Microservices** go one step further. Each service is a separate program, deployed on its own. In the words of James Lewis and Martin Fowler, it is a suite of small services that are independently deployable, and they prefer letting each service manage its own database.

```mermaid
flowchart LR
  subgraph M["Monolith: one unit, one database"]
    direction TB
    M1["All code, boundaries informal"] --> MD[("Database")]
  end
  subgraph MM["Modular monolith: one unit, one database"]
    direction TB
    A["Module A"] --> DB2[("Database<br/>tables owned by modules")]
    B["Module B"] --> DB2
    C["Module C"] --> DB2
  end
  subgraph MS["Microservices: many units, a database each"]
    direction TB
    SA["Service A"] --> DA[("DB A")]
    SB["Service B"] --> DBB[("DB B")]
    SC["Service C"] --> DC[("DB C")]
    SA -. network .-> SB
    SB -. network .-> SC
  end
  M ~~~ MM ~~~ MS
```

| | Monolith | Modular monolith | Microservices |
|---|---|---|---|
| Deployment | one unit | one unit | many units |
| Data | one database | one database, tables owned by modules | a database per service |
| Boundaries | informal | enforced by code and tests | enforced by the network |

Notice that **the boundary is the real difference**. In a modular monolith it is enforced by the compiler and by tests. In microservices it is enforced by the network. A network boundary is stronger, but you pay for it on every single call.

One more thing: neither shape is better by default. A tidy monolith and a tangled set of services both exist, so the shape does not guarantee quality. Guides emphasize different things, but they agree that microservices bring real costs along with their benefits, and that a monolith kept modular can evolve.

---

## 3. Name the problem

Before choosing a shape, name the problem. Four things usually hide behind the word "microservices".

**Deployment.** Today every change ships together in one weekly release, so one broken change blocks everyone. Splitting could let each team release on its own schedule, but only if the services are truly independent. Services that must still be released together give you nothing here.

**Scaling.** If one part of the system needs far more capacity than the rest, separate services let you scale just that part. At Northside we have no evidence of that yet; every module is small. For now this benefit is a guess. Scaling only matters where the load actually is, so measure first and split second.

**Failure isolation.** A bug in one module should not take down the others, and separate processes help with that. But they also create new ways to fail, because services now depend on each other over a network. Isolation is only real if the design lets one service keep working while another is down.

**Team autonomy.** Three teams, each owning part of the code and deciding when to ship it. This is the strongest reason in our story, and it is a people problem before it is a technology problem.

Now put the four reasons against the evidence:

| Reason | Evidence today | Verdict |
|---|---|---|
| Deployment pain | real | a problem today |
| Team conflict | real | a problem today |
| Scaling need | no evidence | a guess |
| Failure isolation | possible, not measured | to watch |

Only two of the four are real problems today, and that matters for what we build first.

**Assumptions.** Three teams of four to six people. A weekly deployment. No evidence that any module needs to scale on its own. Every number here is illustrative. If these assumptions change, the decision may change too: assumptions keep a decision honest, and they tell us exactly what would change it.

---

## 4. The simplest design: a modular monolith

What is the simplest design that fixes the real problems? Not microservices yet. **A modular monolith**: the same single application and the same single database, with clear module boundaries. Starting here also keeps our options open: a well bounded module can later become a service, but a tangled one cannot.

Northside has four modules: **Bookings**, **Patients**, **Billing** and **Notifications**. Each is a package in the same application, and each has one owner team. Each module exposes a small public interface and keeps its internals private. Bookings does not reach into the patients tables. It asks the Patients module through its interface, the same way it would ask a separate service.

```mermaid
flowchart TB
  subgraph APP["Northside application: one deployable unit"]
    direction LR
    subgraph BK["bookings"]
      BKI["BookingService<br/>public"]
    end
    subgraph PT["patients"]
      PTI["PatientDirectory<br/>public interface"]
      PTX["internal: tables and implementation<br/>private"]
      PTI --> PTX
    end
    subgraph NT["notifications"]
      NTI["NotificationSender<br/>public interface"]
      NTX["internal: implementation<br/>private"]
      NTI --> NTX
    end
    subgraph BL["billing"]
      BLI["BillingApi<br/>public interface"]
    end
    BKI -->|"uses the interface"| PTI
    BKI -->|"uses the interface"| NTI
    BKI -. "never the internals" .-x PTX
  end
  APP --> DB[("One database<br/>tables owned by modules")]
```

Follow one booking through the modular monolith. The patient presses Book. Bookings asks Patients for the patient details. Bookings saves the booking. Then it asks Notifications to send a confirmation. Three modules, one process, one database, and one place to read the logs when something goes wrong.

```mermaid
sequenceDiagram
  actor P as Patient
  participant B as Bookings
  participant T as Patients
  participant N as Notifications
  participant D as Database
  P->>B: press Book
  B->>T: find(patientId)
  T-->>B: patient details
  B->>D: save the booking
  B->>N: send(confirmation)
  N-->>B: done
  B-->>P: confirmed
  Note over B,N: three modules, one process, one database
```

**In Java**, this can be as simple as a public interface, with the implementation hidden inside the package:

```java
public interface PatientDirectory {
    Optional<PatientDetails> find(long patientId);
}

// in patients.internal: package-private, invisible to other modules
@Component
class InMemoryPatientDirectory implements PatientDirectory { /* ... */ }
```

Other modules can see the interface and nothing else. If you change the inside, nobody outside notices.

**A boundary nobody checks will erode**, so we enforce it with a test. An architecture test, written with a library such as ArchUnit, fails the build when one module depends on the internals of another:

```java
@ArchTest
static final ArchRule patientsInternalsStayInsidePatients = noClasses()
        .that().resideOutsideOfPackage("..patients..")
        .should().dependOnClassesThat().resideInAPackage("..patients.internal..");
```

**Data gets the same treatment.** It is still one database, but each module owns its own tables (`bookings_*`, `patients_*`, and so on), and other modules do not query them directly. That gives us a clean path to split later, if we ever need to.

What does this fix? Teams work in separate modules, so they stop stepping on each other, and every change is reviewed against an explicit interface. What does it not fix? Deployment is still one weekly release. We will come back to that.

---

## 5. Where it breaks

Now give the design some time. Six months pass. Notifications changes almost every day, with new channels, new templates and new reminders. Billing changes once a month, and only after careful review.

Here the simple design starts to hurt. Every Notifications change waits for the weekly release, and every release also carries Billing code that deserves a slower, more careful review. **Two rhythms, one deployment.**

And the load is uneven. Reminders go out in large bursts every morning. For a few minutes, Notifications needs much more capacity than anything else, yet we can only scale the whole application.

Notice the difference now: we are not guessing anymore. We have two concrete signals, **different rates of change** and **uneven load**. These are exactly the kind of signals a decision record tells you to watch for.

We have three options: keep the monolith and live with it; improve the release process; or extract one module into its own service. Extracting everything is not on the list. We extract one, because only one has evidence.

Notifications is the best candidate. It changes often, it needs different scaling, and its data is small and mostly its own. And nobody needs its answer to finish a booking. That last point matters, and we will test it.

---

## 6. The cost of a network call

Before extraction, Bookings calls Notifications with a method call. It is fast, it cannot get lost on the way, and it fails only when the whole application fails.

After extraction, the same call crosses a network. Same operation, same intention, completely different behavior.

```mermaid
flowchart LR
  subgraph BEFORE["Before: a method call inside one process"]
    direction LR
    B1["Bookings"] -->|"method call: fast, cannot get lost"| N1["Notifications"]
  end
  subgraph AFTER["After: a call across a network"]
    direction LR
    B2["Bookings"] -->|"network: delay, timeout, partial failure, versioned contract"| N2["Notifications service"]
    N2 --> D2[("Its own database")]
  end
  BEFORE ==> AFTER
```

The code in Bookings looks almost the same. What happens at run time is different: new delays, new errors, and a second place to read logs.

**How to extract, in four small steps.** The interface already exists, so keep it. Put a new implementation behind it that calls the service. Run old and new side by side until you trust the new one. Then remove the old code. Each step can be stopped, or undone. In our project the two implementations are `InProcessNotificationSender` and `HttpNotificationSender`, chosen by one property.

**The upside.** Notifications now has its own deployment. A new template can go out in the afternoon, without waiting for Friday and without touching Billing. That is the autonomy we were paying for, and it is real. Notice the condition, though: this only works because the interface was already clean.

**The costs.**

1. **Time.** A network call takes longer than a method call, and how long it takes varies. The caller now has to decide how long it is willing to wait.
2. **Failure.** The call can fail while everything else keeps working. The request might never arrive. It might arrive, but the answer is lost. Or the service might be slow instead of dead. From the caller's side, these can look identical.
3. **Bytes.** The request becomes bytes, crosses the network, and becomes an object again, so every field turns into a contract. And across services, the other side may be running yesterday's version, so contracts must change carefully.
4. **Data.** The new service gets its own database, so no other code can reach into its tables. That is the point, and it is also the price. A join across the two databases is gone, and so is a single transaction that covers both. Data is the hardest thing to move later, which is why boundaries matter so much.

This is an old lesson. The fallacies of distributed computing, written down at Sun Microsystems, start like this: the network is reliable, and latency is zero. Both are false. Lewis and Fowler add that remote calls are more expensive than in-process calls, so remote interfaces have to be coarser grained.

---

## 7. A failure

Now test the design against a failure. A patient books an appointment for ten o'clock. Bookings saves the booking, then calls Notifications to send the confirmation. And Notifications does not answer.

**Design A** waits. Bookings waits for Notifications before it answers the patient. With no timeout, the request waits and waits. Meanwhile more patients arrive, and requests pile up. A problem in Notifications has just become a booking outage.

**Design B** saves the booking first, then tries to notify with a short timeout. If the call fails, the booking still stands. The patient sees the confirmation on screen, and the notification is retried later. (A third design would put a queue between the two services; that is the subject of a later chapter.)

```mermaid
sequenceDiagram
  actor P as Patient
  participant B as Bookings
  participant N as Notifications
  Note over P,N: Design B: save first, then notify with a short timeout
  P->>B: book 10:00
  B->>B: save the booking
  B->>N: send(confirmation) with a timeout
  N--xB: no answer in time
  B->>B: keep it as pending, count the timeout
  B-->>P: booking confirmed on screen
  Note over B,N: later, a limited retry with the same idempotency key
  B->>N: send(confirmation) again
  N-->>B: done
```

Two small rules make this work:

1. **Every network call gets a timeout**, shorter than the patience of the person waiting.
2. **Retries are limited and spaced out**, because a crowd of instant retries can bury a service that is already struggling.

**What design B pays for.** The patient may get the message late. And the message might be sent twice, if a retry crosses with a slow success. So **sending a notification must be safe to repeat**. In the code, each notification carries an idempotency key derived from the booking.

**How do we know it happened?** A timeout fires, and a metric counts it. An alert goes off when failures keep growing. Without that, the failure is silent: bookings work, but nobody is being told. (In the project, `pendingNotificationCount()` is the number such a metric would watch.)

**What risk remains?** The booking and the notification now live in different places, so they can disagree. A booking can exist with no message. Keeping services consistent is a topic for later chapters, with message queues and with sagas.

---

## 8. Compare, and decide

**The shape.** A modular monolith fits small teams and a single deployment. Microservices fit autonomous teams with different release cycles. What changes the answer is mostly the people, not the code.

**The data.** A shared database gives simple joins and simple transactions. A database per service gives autonomy. The answer changes when data ownership becomes a conflict between teams, and not just a technical detail.

**Scaling.** Scaling everything together costs more copies of everything. Scaling per service costs operational complexity, because there is more to deploy, monitor and debug. Choose it when the uneven load is measured, not imagined.

**Organizations matter too.** In 1968, Melvin Conway observed that organizations design systems that copy their own communication structure. Three teams naturally produce three components. So split along the teams you want, not against them.

**The anti-pattern to avoid** is the **distributed monolith**: a system split into services that still have to be deployed together, or that fail together. You pay the full cost of the network and get none of the independence. One cloud architecture guide calls a version of this the "microservice Death Star".

**Monolith first.** Martin Fowler made a related observation in 2015: almost all the successful microservice stories he knew started with a monolith that got too big and was broken up, and even experienced architects find it hard to get boundaries right at the beginning. A modular monolith is a way to learn where the boundaries belong.

**Before you split, check what you need in place.** Automated deployment, because many services mean many releases. Monitoring and tracing, because a request now crosses several processes. And a team that can operate what it builds. Without these, the cost of splitting is higher than the benefit.

**If you do split, do it gradually.** The strangler fig pattern, described by Martin Fowler, draws behavior out of the old system piece by piece. For Northside that means one module at a time, with the modular monolith as the starting point, and a way back if it goes badly.

---

## 9. A decision map and the record

Here is a map for the decision. Is the pain about team independence or release rhythm? Is there measured evidence of uneven load? Are the boundaries stable? If the answers are yes, extract one module. If not, stay modular. It is a map, not a rule: it points you to the right question, and your evidence supplies the answer.

```mermaid
flowchart TD
  Q1{"Is the pain about team independence<br/>or release rhythm?"}
  Q2{"Is there measured evidence<br/>of uneven load?"}
  Q3{"Are the boundaries stable?"}
  X["Extract one module<br/>and record an ADR"]
  S["Stay modular<br/>and revisit when the signals change"]
  Q1 -- yes --> Q2
  Q1 -- no --> S
  Q2 -- yes --> Q3
  Q2 -- no --> S
  Q3 -- yes --> X
  Q3 -- no --> S
```

Our record might read like this:

```markdown
# ADR-002: Keep the modular monolith; extract only Notifications

## Status
Accepted

## Context
Three teams, a weekly release, and two measured signals on Notifications:
a much faster rate of change, and bursty morning load.

## Decision
Keep the modular monolith, and extract only Notifications.

## Consequences
+ Independent releases for Notifications.
- Network calls, a second deployment, and a consistency problem to manage.

## Revisit when
- A second module shows the same evidence.
- The number of teams grows.
- The cost of operating the extra service outweighs its benefit.
```

Until one of those signals appears, we stay as we are.

So, monolith or microservices? That was never the real question. The real question is **which problem you are solving, and what you are willing to pay for it**. If you can answer that, either shape can be the right one.

---

## 10. Common mistakes and exercises

### Common mistakes

- Splitting before the boundaries are stable.
- Splitting by technical layer instead of by business capability.
- Sharing one database between services, which keeps the coupling and adds the network.
- Splitting everything at once.

### Check yourself

1. Your team says "we need microservices". Which question do you ask first?
2. What is the real difference between a modular monolith and microservices?
3. Name two costs that appear the moment a method call becomes a network call.
4. Why is "send a notification" a good first candidate to extract, and what must be true of it?
5. A timeout fires in the middle of a call. Did the other side do the work? What does that imply for retries?
6. What makes a system a distributed monolith?
7. Write two signals that would reopen the decision in the ADR.

**Exercises.**

- Add a new module (for example `reports`) with its own public interface, and add the matching ArchUnit rule.
- Try to call `InMemoryPatientDirectory` from `BookingService`. What fails, and where: at compile time or in the test?
- Run with `notifications.mode=remote` and no service listening. What does the patient see? How long does the request take?
- Add a limit to the retries and a delay between them. What should happen to a notification that never succeeds?

---

## 11. The code, explained

The project in [`code/`](code) is a small **Java 21 / Spring Boot 4** application (Maven). It stays in memory on purpose, so the focus is on the boundaries and on the failure, not on persistence.

### Layout

```text
code/src/main/java/com/fromdevtodev/northside/
├─ NorthsideApplication.java
├─ patients/        public: PatientDirectory, PatientDetails
│  └─ internal/     private: InMemoryPatientDirectory
├─ notifications/   public: NotificationSender, Notification, NotificationFailedException
│  └─ internal/     private: InProcessNotificationSender, HttpNotificationSender
├─ billing/         public: BillingApi
│  └─ internal/     private: FixedPriceBilling
└─ bookings/        public: BookingService, Booking, BookingResult, NotificationStatus
                    (the REST controller and the pending list are package-private)
code/src/test/java/com/fromdevtodev/northside/
├─ ModuleBoundariesTest.java                      ArchUnit: the boundaries
├─ bookings/BookingServiceTest.java               the failure: Notifications does not answer
└─ notifications/internal/HttpNotificationSenderTest.java   the timeout
```

### The boundary: public interface, private internals

Each module has its public types in the module package and its implementation in `internal`. Implementations are package-private (no `public`), so the compiler already stops other packages from using them. The ArchUnit test (`ModuleBoundariesTest`) is the second line of defense: it also catches the day someone makes a class public "just for now". A fourth rule checks that modules are free of cycles.

### The service: design B in code

`BookingService.book` does three things, in this order: ask Patients through `PatientDirectory`, save the booking, and then try to notify.

```java
Booking booking = new Booking(ids.incrementAndGet(), patientId, slot);
synchronized (bookings) { bookings.add(booking); }          // save first

Notification confirmation = new Notification(
        "booking-" + booking.id(), patient.email(), "Your appointment is confirmed for " + slot);
try {
    notifications.send(confirmation);
    return new BookingResult(booking, NotificationStatus.SENT);
} catch (NotificationFailedException e) {
    pending.add(confirmation);                               // retried later
    return new BookingResult(booking, NotificationStatus.PENDING);
}
```

The booking is saved before the call, so a failure cannot lose it. The checked exception `NotificationFailedException` forces every caller to decide what to do when the call fails, which is the point of this chapter. `retryPendingNotifications()` is meant to be called by a scheduler, so retries are spaced out by the schedule and not by a tight loop. The idempotency key (`booking-<id>`) is what makes a repeated send safe.

### The network call and its timeout

`HttpNotificationSender` is the "after extraction" implementation. It sets a timeout on the request, sends the idempotency key as a header, and turns every failure (timeout, connection error, a non-2xx answer) into the same `NotificationFailedException`. From the caller's side these cases look identical, exactly as the video says.

```java
HttpRequest request = HttpRequest.newBuilder(url)
        .timeout(timeout)
        .header("Idempotency-Key", n.idempotencyKey())
        .POST(HttpRequest.BodyPublishers.ofString(body))
        .build();
```

Switching between the two implementations is a configuration change (`notifications.mode=local` or `remote`), and `BookingService` does not change. That is the "keep the interface" step of the extraction.

### The tests

- `ModuleBoundariesTest` fails the build when a module uses another module's `internal` package, or when modules depend on each other in a circle.
- `BookingServiceTest` uses a sender that can be switched to "does not answer". It checks that the booking stands, that the status is `PENDING`, that a later retry delivers it once, and that sending the same key twice is harmless.
- `HttpNotificationSenderTest` starts a local server that answers after 3 seconds and checks that a sender with a 300 ms timeout gives up in well under 2 seconds.

### Run it

```bash
cd code
mvn test                  # architecture, failure and timeout tests
mvn spring-boot:run       # http://localhost:8080

curl -i -X POST localhost:8080/bookings -H 'Content-Type: application/json' \
  -d '{"patientId":1,"slot":"2030-01-01T10:00:00"}'
```

Requirements: Java 21 and Maven (no Docker needed). Try `-Dnotifications.mode=remote` (as a JVM or Spring argument) with nothing listening on the configured URL, to see design B on a real failure.

---

## 12. References

- J. Lewis and M. Fowler, [Microservices](https://www.martinfowler.com/articles/microservices.html) (2014).
- M. Fowler, [Monolith First](https://www.martinfowler.com/bliki/MonolithFirst.html) (2015) · [Strangler Fig](https://www.martinfowler.com/bliki/StranglerFigApplication.html) (2024).
- AWS Well-Architected, [Choose how to segment your workload](https://docs.aws.amazon.com/wellarchitected/latest/framework/rel_service_architecture_monolith_soa_microservice.html).
- M. Conway, *How Do Committees Invent?*, Datamation, 1968.
- Oracle Developers, [Fallacies of distributed systems](https://blogs.oracle.com/developers/post/fallacies-of-distributed-systems) (the eight fallacies, attributed to Peter Deutsch and others at Sun Microsystems).
- [ArchUnit User Guide](https://archunit.org/userguide/html/000_Index.html).
- M. Nygard, [Documenting Architecture Decisions](http://thinkrelevance.com/blog/2011/11/15/documenting-architecture-decisions) (2011).
