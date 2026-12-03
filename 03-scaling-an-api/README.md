# 03 · What Happens When Millions of Users Hit Your API?

> [![YouTube](https://img.shields.io/badge/-YouTube-FF0000?style=flat-square&logo=youtube&logoColor=white)](https://www.youtube.com/watch?v={{YOUTUBE_VIDEO_ID}}) Written chapter for the video **What Happens When Millions of Users Hit Your API?** — *System Design: From Developer to Software Architect*, by From Dev to Dev.
> It follows the video in the same order, with more detail, extra diagrams and the Java code.
> Previous: 02 · Monolith vs Microservices: How Do You Choose? · Next: [04 · How to Choose the Right Database](../04-choosing-a-database/README.md)

**Northside Clinic** is a fictional clinic used as a running example. It is not a real company, and nothing here describes any real company's architecture. **Every number in this chapter is illustrative**: a peak of 50 000 requests per second, about 20 ms per request, about 500 requests per second per instance, pools of 10 connections. They are assumptions to reason with, not measurements. If your real numbers differ, the design changes with them.

## What you will take away

- The difference between latency and throughput, and how Little's law connects them.
- The path of a request: name, load balancer, gateway, service, database.
- How load balancers spread traffic and notice unhealthy instances.
- Why scaling out means taking state out of the instances, and what that costs.
- How to test the design against a failure, and why the bottleneck moves to the database.
- How to record the decision and the signals that would reopen it.

## Contents

1. The peak
2. Latency vs throughput
3. What success means, and back-of-the-envelope sizing
4. The simplest design, and where it breaks
5. The request path
6. Load balancing
7. Stateless services
8. A failure
9. Autoscaling, and the next bottleneck
10. Decide and record
11. Check yourself
12. The code, explained
13. References

---

## 1. The peak

Northside announces free vaccination for everyone. At nine in the morning the news goes out, and thousands of people open the app at the same moment. The booking API slows down. Then it stops answering. Nobody changed any code, and nothing is broken in the usual sense. The only thing that changed is how many people arrived at once.

So the question for this chapter is: **what changes between serving one user and serving a million?** It is not a question about clever code. A request that takes 20 ms on a quiet day takes the same 20 ms at the peak. What changes is how many of them must be served *at the same time*.

First, a small correction. We do not count users, we count **requests**. One person can send ten requests in a minute, and a million people can send almost none. Design starts from requests per second, because that is what a server actually has to handle.

The method is the same as in the previous chapters: understand what success means, start from the simplest design, find where it breaks, compare the options as trade-offs, test them against a failure, and record the decision.

**The idea in one sentence:** scaling out is not adding servers. It is taking the state out of the servers, so that any server can answer any request, and then spreading the traffic with a way to notice which servers are unwell.

## 2. Latency vs throughput

Two words first.

- **Latency** is how long *one* request takes, from the moment it is sent to the moment the answer arrives. It is what one patient feels.
- **Throughput** is how many requests the system completes *every second*. It is what the whole crowd needs.

A system can have excellent latency for one user and poor throughput for a thousand, and the opposite can happen too. They are related, but they are not the same number.

Be careful with averages. If most requests take 20 ms and a few take several seconds, the average still looks fine while those few patients stare at a spinner. That is why teams also look at the slowest few percent of requests, not only the average.

### Little's law

A small formula connects these ideas. **Little's law** (J. D. C. Little, 1961) says that, for a stable system, the average number of requests inside the system equals the arrival rate multiplied by the average time each one spends there:

```text
L = λ × W
requests inside = arrivals per second × average seconds per request
```

With our illustrative numbers: 50 000 requests per second × 0.020 s = **about 1 000 requests in flight at any moment**. That is the real size of the problem.

The formula also says something uncomfortable. If the time per request doubles, the number of requests inside the system doubles too, without a single new arrival. **Slowness feeds on itself.** Keep that in mind: we are about to watch it happen.

## 3. What success means, and back-of-the-envelope sizing

What does success look like at nine in the morning? Three things:

1. Patients get an answer fast enough to feel instant.
2. The service stays available, even when a machine fails.
3. The cost stays reasonable: we cannot pay for peak capacity all day long.

Our assumptions (all illustrative): a peak of 50 000 requests per second, about 20 ms per request, one instance that sustains about 500 requests per second, one country and one region.

The arithmetic is short:

```text
50 000 requests/s ÷ 500 requests/s per instance = 100 instances
```

And that is with every instance working at its limit. A machine at its limit has no room for a bad moment, so we plan for more than 100, and we plan for a failure (section 8).

Notice also that the peak is not a normal day. For most of the day a handful of instances is enough. The design has to grow for the peak and shrink afterwards: we want **elasticity**, not a permanent crowd of idle machines. The class `CapacityPlanner` in the code folder holds this arithmetic, and its tests contain exactly these numbers.

## 4. The simplest design, and where it breaks

The simplest design is the one we already have: one instance of the application and one database. For a normal day it is exactly right. Few requests, fast answers, one place to look when something goes wrong.

Now the peak arrives. That instance handles about 500 requests per second, and 50 000 are knocking. Requests wait for a free thread and the queue grows. Remember Little's law: a longer wait means more requests inside the system, which means a longer wait.

It gets worse. The apps on the patients' phones give up after a few seconds and try again. Each retry is one more request added to a crowd that was already too large, so the system receives more traffic exactly when it is least able to cope. This is how a slow service becomes a dead one.

### Option one: scale up

The natural first idea is to buy a bigger machine. This is **vertical scaling**: more processors and more memory in the same place. It is simple, because the code does not change, and for many systems it is the right first step.

But it has two limits. A single machine has a ceiling, and the cost usually grows faster than the capacity as you approach it. And it is still one machine: if it fails, everything fails. A bigger server is a bigger single point of failure.

### Option two: scale out

**Horizontal scaling** means many ordinary machines, each running the same application. Capacity grows by adding instances, and one failure removes only a small part. But two questions appear:

1. Who decides which instance gets each request?
2. What if the instances disagree with each other?

The first question is answered by the load balancer (sections 5 and 6). The second is the subject of section 7.

## 5. The request path

Follow one request. A patient opens the app and presses *Book*. The request passes through several places before the database ever sees it. Each place has a job, and each can become a limit.

```mermaid
flowchart LR
  P["Patient's app"] -->|"1 name"| D["DNS"]
  D -->|"address"| LB["Load balancer"]
  LB -->|"2 spreads"| G["API gateway"]
  G -->|"3 routes by path"| S["Service instances"]
  S -->|"4 data"| DB[("Database")]
```

1. **The name.** The app does not know where the API lives. It knows a name, and the **domain name system (DNS)** turns that name into an address. The answer can be one address, several, or different addresses for different places.
2. **The load balancer** is the front door. It receives every request and passes each one to one of the instances behind it. To the outside world there is one address; behind it, there can be many machines.
3. **The API gateway** is the place for rules that apply to every request: checking who is calling, and sending each path to the right service. In a small system the load balancer and the gateway can be the same piece of software.
4. **The service**, where the booking logic lives.
5. **The database.**

Five stops. We will look closely at the middle ones, and then see where the next problem hides.

## 6. Load balancing

A load balancer has three jobs: it **spreads** requests across instances, it **notices** which instances are unwell and stops sending them traffic, and it lets us **add or remove** instances without the patients noticing.

```mermaid
flowchart LR
  C["Patients"] --> LB["Load balancer (layer 7)"]
  LB -->|"traffic"| I1["Instance 1: healthy"]
  LB -->|"traffic"| I2["Instance 2: healthy"]
  LB -.->|"no traffic: out of rotation"| I3["Instance 3: failed its health check"]
  HC["Health check:<br/>can you serve a request?"] -.-> I1
  HC -.-> I2
  HC -.-> I3
  LB --- HC
```

### How deep does it look: layer 4 or layer 7

- A **layer 4** load balancer works with connections. It sees addresses and ports and sends each connection to one instance, without reading the request. Cloud providers describe their network load balancers this way: a flow is hashed to a target, and each TCP connection goes to one target.
- A **layer 7** load balancer reads the request itself, so it can decide by path, by header or by cookie. Application load balancers work at this level, and they also run health checks.

The trade-off: layer 4 does less work per request. Layer 7 does more, because it reads the request, and in return it can do more, such as sending `/bookings` and `/reports` to different groups of instances. Choose the simplest one that covers what you need.

### How it chooses: round robin and least connections

- **Round robin** sends the first request to the first instance, the second to the second, and so on, in turn. It is the default in many load balancers, and it works well when requests cost about the same.
- But requests do not all cost the same. A slow report can keep an instance busy while a quick lookup finishes in a blink. **Least connections** (or *least outstanding requests*) sends each new request to the instance with the fewest active ones, so busy instances get a rest.

### Health checks

The load balancer asks each instance, every few seconds, whether it is fine. An instance that does not answer, or answers with an error, is taken out of the rotation. When it recovers, it comes back. There are two ways to know:

- An **active** check asks on a schedule, for example by calling a small health address.
- A **passive** check watches real traffic and counts failures. If one instance fails a few requests in a row, it is set aside for a while.

Many systems use both. The `nginx.conf` in the code folder is a passive example (`max_fails` and `fail_timeout`).

A good health check answers one precise question: *can this instance serve a request right now?* An instance that is still starting, or that has lost its database, should say no, so that no patient is sent there. The check must be **honest**, and it must be **cheap**. Spring Boot's actuator offers `/actuator/health/readiness` for exactly this purpose.

### The balancer is a dependency too

If the load balancer is a single machine, we have moved the single point of failure, not removed it. In practice a load balancer runs as a redundant pair, or it is a managed service from the cloud. We treat it as available, and remember that it is a piece we depend on.

## 7. Stateless services

Now the second question: what if the instances disagree?

When Alex logs in, the application remembers that Alex is logged in, and keeps that in its memory. That memory is the **session**. Alex's next request is sent by the load balancer to a different instance. That instance has never heard of Alex. It asks Alex to log in again. Or worse, it shows an empty cart or loses a half-finished booking. Nothing failed. The design simply put the information in one place and the traffic in another.

### Sticky sessions

There is a shortcut: **sticky sessions** tell the load balancer to send every request from the same patient to the same instance. It works, and it needs no change in the code. But it has a cost. Load becomes uneven, because some patients are heavier than others. And when an instance dies, every session it held dies with it.

This is why the *Twelve-Factor App* method, in its factor on processes, says that processes should be stateless and share nothing, and that sticky sessions should not be relied upon. Take that as strong advice rather than as a law. It points at the real fix.

### The real fix: move the state out

```mermaid
flowchart LR
  subgraph BEFORE["Before: state inside each instance"]
    direction LR
    C1["Alex"] --> L1["Load balancer"]
    L1 -->|"login"| A1["Instance 1<br/>session: alex"]
    L1 -->|"next request"| A2["Instance 2<br/>no session: log in again"]
  end
  subgraph AFTER["After: state in a shared store"]
    direction LR
    C2["Alex"] --> L2["Load balancer"]
    L2 --> B1["Instance 1<br/>no local state"]
    L2 --> B2["Instance 2<br/>no local state"]
    B1 --> R[("Redis<br/>sessions with expiry")]
    B2 --> R
  end
  BEFORE ==> AFTER
```

The session goes to a shared store such as Redis, with an expiry time. Now any instance can serve any request, because it looks the session up in the same place. Instances become interchangeable, and interchangeable instances can be added and removed freely.

Another way is to put the state **in the request itself**. After login the patient receives a signed token and sends it with every call. Any instance can check the signature and read who the patient is, without asking anyone. The price: a token is hard to take back before it expires.

### Stateless does not mean "no state"

Notice what we did. *Stateless* means the state lives somewhere else. We moved it to a store that now has to be fast, available and safe. That is the honest trade: more elasticity in the application, and one more piece to run.

State also hides in other places: files saved on the local disk, counters kept in memory, jobs scheduled inside one instance. Anything that one instance knows and the others do not will, sooner or later, break the rule that *any instance can answer any request*.

## 8. A failure

Test the design against a failure. It is a quarter past nine, in the middle of the peak, and one instance dies: the machine failed, or the process ran out of memory. The load balancer does not know yet.

```mermaid
sequenceDiagram
  actor P as Patient's app
  participant LB as Load balancer
  participant A as Instance A (dies)
  participant B as Instance B
  P->>LB: request
  LB->>A: forward
  Note over A: crashes
  A--xLB: no answer (timeout)
  Note over LB: the check has not noticed yet
  LB->>B: bounded retry on another instance
  B-->>LB: 200
  LB-->>P: answer
  Note over LB,A: after a few failed checks, A leaves the rotation
  P->>LB: next request
  LB->>B: only healthy instances
```

For a few seconds, some requests are still sent to the dead instance. Those requests fail. Patients see an error, and their apps retry. The retries land on other instances, which are already busy. The failure is small, but it has just added load to everybody else.

The health check notices. After a few failed checks the instance is removed from the rotation, and new requests go only to healthy ones. The patients who were in the middle of a request retry, and this time they succeed.

This works only if the others can absorb the extra work. That is why we plan for **at least one spare instance**: if we need 100 for the peak, we run 101 or more. Spare capacity is not waste. It is what turns a failure into a non-event.

Two rules make this safe:

1. **Retries must be limited and spaced out**, so that a crowd of patients does not become a second crowd.
2. **The operations being retried must be safe to repeat**, so that a retried booking does not create a second booking. We return to this rule in later chapters.

**The remaining risk** is a *retry storm*. If every client retries at the same moment, a recovering system can be knocked down again. Protecting a system from its own clients has its own techniques, and they have a chapter later in the course.

## 9. Autoscaling, and the next bottleneck

How many instances do we run? We do not want 101 all day. **Autoscaling** adds instances when a signal rises, such as processor use or requests per instance, and removes them when it falls. The system follows the load.

But autoscaling has a delay. A new instance has to be created, started, warmed up and declared healthy before it receives traffic. That can take minutes. A peak that arrives in seconds will not wait for it. Here the peak is not a surprise: Northside announced it. So we can add capacity ahead of time, on a **schedule**, and keep autoscaling for what we did not predict. Knowing your traffic is a design tool.

### The next bottleneck

Suppose it all works: the load balancer spreads the requests, the instances are stateless and the health checks are watching. What is the next bottleneck? Look behind the instances. Every one of them talks to the same database.

```mermaid
flowchart LR
  subgraph APP["Application layer: scaled out"]
    direction TB
    I1["Instance 1<br/>pool of 10"]
    I2["Instance 2<br/>pool of 10"]
    I3["... 100 instances<br/>pool of 10"]
  end
  APP -->|"100 x 10 = 1 000 connections (illustrative)"| DB[("PostgreSQL<br/>max_connections: typically 100")]
  APP -.->|"a pooling layer keeps the connections to the database few"| PL["Connection pooler"]
  PL -.-> DB
```

Each instance keeps a pool of connections to the database, say 10. With 100 instances that is **1 000 connections**. A default PostgreSQL server allows about 100 (`max_connections`; the documented default is typically 100). We scaled the application layer, and we just made the database the limit. `CapacityPlanner.maxPoolPerInstance` shows how quickly the budget runs out: with 101 instances and a reserve of 10 connections, the database cannot give each instance even one.

Making every pool bigger does not help. A small pool, kept busy, often works better than a large one, because the database can only work on so many things at once (the HikariCP documentation has a good page on pool sizing). The answer goes the other way: **fewer connections per instance, a pooling layer in front of the database, and fewer trips to the database altogether.**

That last point opens other doors. Keeping answers close, so the database is asked less often, is the subject of the caching chapter. Choosing a database that fits the workload is the subject of the next chapter. For now, just name the bottleneck: it is the database.

## 10. Decide and record

Let us compare.

| Decision | Option A | Option B | We choose |
|---|---|---|---|
| Scaling | Vertical: simple, the code stays as it is, until the ceiling | Horizontal: more capacity, tolerates failures; needs stateless instances, a load balancer and more machines to operate | Horizontal |
| State | Local session: fast and easy | External state: a network call and a store to run, but any instance serves any patient | External |
| Balancer | Layer 4: enough if we only spread connections | Layer 7: worth its cost to route by path or header | Layer 7 |

**The record:**

- **Title:** Scale the booking API horizontally behind a layer 7 load balancer.
- **Context:** a predictable peak (illustrative: 50 000 requests per second) and a database behind it.
- **Decision:** stateless instances, sessions in a shared store, health checks, and one spare instance.
- **Consequences:** more to run, and a database that is now the next limit.

**Revisit when:** the database connections approach their limit; the cost of idle capacity outweighs its value; or one path needs so much more capacity than the rest that it deserves its own service, which takes us back to the previous chapter.

**The whole path:** a request leaves the app, finds an address by name, reaches the load balancer, passes the gateway, lands on any healthy instance, which reads its session from a shared store, and finally asks the database. Every step is a place where something can slow down, and a place where we can look.

So, what changes between serving one user and serving a million? The code barely changes. What changes is that **you can no longer depend on any single machine, or on what one instance remembers.**

## 11. Check yourself

1. At 30 000 requests per second and 40 ms per request, how many requests are in flight on average? What happens to that number if latency doubles?
2. If one instance sustains 300 requests per second, how many do you need for a peak of 12 000, with one spare?
3. Why does a sticky session make an instance failure worse?
4. Name two kinds of state, other than sessions, that can make an instance "not interchangeable".
5. You have 40 instances with pools of 20 against a database that allows 500 connections. Is there a problem? What would you change first?
6. Give one reason to choose layer 4 and one to choose layer 7.

<details>
<summary>Answers</summary>

1. 30 000 × 0.040 = 1 200 in flight; at 80 ms it is 2 400.
2. 12 000 ÷ 300 = 40, plus one spare = 41.
3. All the sessions held by the dead instance are lost, so every patient who was "stuck" to it must log in again, at the worst possible moment.
4. Files on the local disk, counters in memory, jobs scheduled inside one instance.
5. 40 × 20 = 800 connections, more than 500. Reduce the pool size or put a pooling layer in front of the database.
6. Layer 4: you only need to spread connections and want less work per request. Layer 7: you need to route by path, header or cookie.

</details>

## 12. The code, explained

The project in [`code/`](code) is a small **Java 21 / Spring Boot 4** application (Maven). Its only purpose is to make session state *visible*: every reply says which instance answered, so you can watch a session get lost, and then fixed.

### Layout

```text
code/
├─ pom.xml
├─ Dockerfile                  builds one instance
├─ docker-compose.yml          three instances + Redis + NGINX
├─ nginx.conf                  the load balancer (round robin, passive health check, bounded retries)
└─ src/
   ├─ main/java/com/fromdevtodev/northside/scaling/
   │  ├─ NorthsideScalingApplication.java
   │  ├─ session/
   │  │  ├─ SessionStore.java            where session state lives (interface)
   │  │  ├─ InMemorySessionStore.java    state inside the instance (profile: not "redis")
   │  │  ├─ RedisSessionStore.java       state in Redis, with expiry (profile: "redis")
   │  │  ├─ SessionController.java       /login, /whoami, /cart
   │  │  └─ ReadinessController.java     /admin/ready: stop taking traffic
   │  └─ sizing/CapacityPlanner.java     the arithmetic of sections 2, 3, 8 and 9
   └─ test/java/...                       CapacityPlannerTest, SessionControllerTest
```

### The abstraction that makes the fix small

`SessionController` talks only to the `SessionStore` interface. Moving the state out of the instance is a change of one implementation, selected by a Spring profile: `InMemorySessionStore` for the default, `RedisSessionStore` for `redis`. Every reply includes the `instance` that answered:

```java
public record Reply(String instance, String patient, List<String> cart, String note) {}
```

### Reproduce the lost session

You need Docker. From the `code/` folder:

```bash
docker compose up --build
```

NGINX listens on port 8080 and balances, round robin, across `app1`, `app2` and `app3`. Use `-c` so `curl` keeps the cookie:

```bash
curl -s -c jar.txt -X POST "localhost:8080/login?patient=alex"   # answered by app1
curl -s -b jar.txt localhost:8080/whoami                          # app2: 401, "please log in again"
curl -s -b jar.txt localhost:8080/whoami                          # app3: 401 again
curl -s -b jar.txt localhost:8080/whoami                          # app1: found
```

Nothing failed. The information is in one place and the traffic in another. Now move the state out:

```bash
docker compose down
SESSION_MODE=redis docker compose up --build
```

Repeat the same requests. Whichever instance answers, `whoami` finds Alex, because they all read the same Redis. The `RedisSessionStore` keeps each session in a hash with a 30-minute expiry that is renewed when the session is used.

### Watch the health check work

With the `redis` mode running, stop one instance and keep calling the API:

```bash
docker compose stop app2
for i in 1 2 3 4 5 6; do curl -s -b jar.txt localhost:8080/whoami; echo; done
```

For a moment NGINX may try `app2`; `proxy_next_upstream` retries the request on another instance (bounded by `proxy_next_upstream_tries 2`), and after two failures in a row (`max_fails=2`) the instance is set aside for 10 seconds (`fail_timeout`). That is a **passive** health check. The open-source NGINX does not run active checks; load balancers such as the cloud ones, HAProxy or Envoy do.

To see an *honest readiness check*, ask an instance to refuse traffic without killing it:

```bash
docker compose exec app1 sh -c "curl -s -X POST 'localhost:8080/admin/ready?ready=false'"
docker compose exec app1 sh -c "curl -s -o /dev/null -w '%{http_code}' localhost:8080/actuator/health/readiness"   # 503
```

(If `curl` is not present in the image, use any HTTP client from your machine with a published port.) A balancer that runs active checks against `/actuator/health/readiness` would now take `app1` out of the rotation, which is exactly how a rolling deploy drains an instance.

### The arithmetic as code

`CapacityPlanner` is pure Java, so its tests are plain JUnit:

```java
CapacityPlanner.requestsInFlight(50_000, 0.020);   // 1 000.0  (Little's law)
CapacityPlanner.instancesNeeded(50_000, 500);       // 100
CapacityPlanner.withSpare(100, 1);                  // 101
CapacityPlanner.databaseConnections(100, 10);       // 1 000
CapacityPlanner.maxPoolPerInstance(100, 10, 101);   // 0: the database cannot serve this fleet
```

Change the inputs to your own system. A design is only as honest as its assumptions.

### Run the tests

```bash
mvn test
```

`SessionControllerTest` reproduces the lost session without any network: two controllers with separate in-memory stores lose the session, and two controllers sharing one store do not.

### What this project leaves out

Production-grade sessions (use Spring Session with Redis rather than hand-written storage), authentication and token validation, a real database and connection pool, TLS, and metrics. They are deliberately missing so the focus stays on the idea of this chapter.

## 13. References

- J. D. C. Little, *A Proof for the Queuing Formula: L = λW*, Operations Research, 1961. Summary: Wikipedia, "Little's law".
- AWS, Elastic Load Balancing documentation: *Application Load Balancer* (layer 7, health checks, round robin and least outstanding requests) and *Network Load Balancer* (layer 4, flow hash).
- NGINX, *HTTP Load Balancing* (administration guide): round robin, least connections, passive health checks.
- *The Twelve-Factor App*, factor VI, Processes: https://12factor.net/processes
- Spring Boot reference, Kubernetes probes (liveness and readiness): https://docs.spring.io/spring-boot/
- Spring Session reference documentation.
- PostgreSQL documentation, *Connections and Authentication* (`max_connections`).
- HikariCP wiki, *About Pool Sizing*.

All sources were read on 2 December 2026. The claims about autoscaling delay, retry storms and the trade-offs of vertical scaling are presented as general engineering principles and are not tied to a single source. Northside Clinic is fictional, and all figures in this chapter are illustrative.
