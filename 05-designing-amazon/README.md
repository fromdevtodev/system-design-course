# 05 · How Would You Design Amazon?

> [![YouTube](https://img.shields.io/badge/-YouTube-FF0000?style=flat-square&logo=youtube&logoColor=white)](https://www.youtube.com/watch?v={{YOUTUBE_VIDEO_ID}}) Written chapter for the video **How Would You Design Amazon?** — *System Design: From Developer to Software Architect*, by From Dev to Dev.
> It follows the video in the same order, with more detail, extra diagrams and the Java code.
> Previous: [04 · How to Choose the Right Database](../04-choosing-a-database/README.md) · Next: [06 · How Does Netflix Handle Millions of Viewers?](../06-designing-netflix/README.md)

> **Disclaimer.** This is an *illustrative design* for an online store with requirements similar to a very large one. It does **not** describe the private architecture of any real company, and the name in the title is only a hook. **Northside Market** is a fictional store. **Every number in this chapter is illustrative**: ten million products, about one hundred reads for each write, a reservation of ten minutes. They are assumptions to reason with, not measurements.

## What you will take away

- Why selling the last item twice is a **race condition**, and how one conditional `UPDATE` lets the database decide.
- How a **reservation with an expiry** holds stock without blocking it forever.
- How to model an order as an **explicit state machine** with allowed and forbidden moves.
- Which data may be eventually consistent (the stock shown) and which may not (the stock at the moment of purchase).
- How to draw **domain boundaries** (catalog, cart, inventory, orders, payments) without needing microservices.
- How to test the design against a failure at the **payment boundary**, and how states, idempotency keys and reconciliation contain it.

## Contents

1. The last item
2. What a store does
3. What success means
4. The simplest design, and where it breaks
5. Inventory: closing the gap
6. The order as a state machine
7. The domains
8. Payment and failure
9. Decide and record
10. Check yourself
11. The code, explained
12. References

---

## 1. The last item

One item is left in stock. Two shoppers look at the same page, both see "only one left", and both press **Buy** at the same moment. Which one gets the item, and what does the other get?

It is the same problem as the first chapter, where two patients tried to book the same slot, with one difference: here there is **money** involved, and someone else holds the card.

**The question:** how do you avoid selling what you do not have, without slowing the store down? Selling the same item twice breaks a promise. Slowing everything down so that never happens breaks the business in a different way.

**The idea in one sentence:** an order is not an operation. It is a sequence of states, with money and inventory that must end up consistent.

## 2. What a store does

A store does five jobs: people **browse** a catalog, **search**, fill a **cart**, **buy**, and **pay**. To the shopper it looks like one smooth path, but the jobs are very different:

| Job | What it needs |
|---|---|
| Catalog | Fast, from many people at once, can be slightly out of date |
| Cart | Temporary; losing it is annoying, not a disaster |
| Stock at purchase | **Exact** |
| Order | Must never be lost |
| Payment | Done by someone else |

Reads outnumber writes by a wide margin. We assume (illustrative) about one hundred page reads for each purchase. Two things must end up in agreement: **the money we charged and the goods we promised**. Charge without delivering and someone is angry; promise without charging and we lose money. Both are failures of consistency.

So for every piece of data, ask: *can it be a little late?* The number shown on the product page can. The number at the moment of purchase cannot. That one distinction shapes the whole design.

## 3. What success means

- The catalog answers fast, even on the busiest day.
- Stock is correct when someone buys.
- An order is reliable and never silently disappears.
- The payment, which we do not control, is handled safely.

Assumptions (all illustrative): about ten million products, reads outnumber writes about one hundred to one, payments are done by an external provider, and one country (which keeps taxes, languages and delivery simple). Ten million rows is a size a well-run database server handles. What hurts is **how many people read them at the same time**, and how that traffic competes with the purchases.

Left out on purpose, and covered in later chapters: full sagas, idempotency in depth, caching and recommendations.

**The invariant.** An invariant is something that must always be true. Ours: **the stock of a product can never be below zero.** Everything below is a defence of that sentence.

## 4. The simplest design, and where it breaks

The simplest design is one application and one database, with a `product` table (including a stock number), a `cart` table and an `order` table. A purchase reads the stock, and if it is greater than zero it subtracts one and creates the order: *check, then change*. With one shopper at a time it works perfectly. It breaks in two different ways.

**Problem one: load.** Every product page is a read of the same database that handles purchases. The part of the system that makes money, the checkout, slows down because of the part that makes none.

**Problem two: correctness.** Both shoppers read the stock and see one. Both checks pass. Then both write:

```mermaid
sequenceDiagram
  participant A as Shopper A
  participant B as Shopper B
  participant DB as Database
  Note over DB: stock = 1
  A->>DB: read stock
  DB-->>A: 1
  B->>DB: read stock
  DB-->>B: 1
  A->>DB: stock = stock - 1
  B->>DB: stock = stock - 1
  Note over DB: stock = -1 and two orders exist
  rect rgb(221, 244, 233)
    Note over A,DB: the fix: one conditional statement
    A->>DB: UPDATE ... SET stock = stock - 1 WHERE stock >= 1
    DB-->>A: 1 row changed, you got it
    B->>DB: the same UPDATE, waits for A, then re-checks
    DB-->>B: 0 rows changed, sold out
  end
```

The stock becomes minus one, and two orders exist for one item. *Check* and *change* are two separate steps, and between them the world can move: another request slips into the gap. This is a race condition, and it does not show up in tests with a single user.

These are two different problems and they need different answers. Do not mix them up.

## 5. Inventory: closing the gap

### A conditional update

Remove the gap. Instead of reading the stock and then changing it, ask the database to do both in **one statement**:

```sql
UPDATE product
SET stock_available = stock_available - 1
WHERE id = 7 AND stock_available >= 1;
```

The condition and the change travel together. The application learns the result from the **number of rows changed**: one row means we got the item; zero rows means the stock was already empty. With two shoppers at once, the second `UPDATE` waits for the first; when the first commits, it **re-checks its condition against the new row**. This is how PostgreSQL behaves at its default *Read Committed* isolation level, as its documentation describes. The database decided who won, and nobody had to guess.

The loser gets an honest answer — *sorry, this item just sold out* — which is far better than a confirmation email followed by an apology. The cost is one more case on the screen.

### A cart is not a purchase: reservations

A purchase takes minutes: add to cart, think, find a card, pay. During that time the unit should be **reserved**: still in stock, but promised to one shopper. A reservation has an **expiry** (illustrative: ten minutes), so people who walk away do not block stock forever.

```mermaid
stateDiagram-v2
  [*] --> ACTIVE: reserve (conditional UPDATE changed one row)
  ACTIVE --> CONFIRMED: payment succeeded before expiry
  ACTIVE --> RELEASED: expired, or the order was cancelled
  CONFIRMED --> [*]
  RELEASED --> [*]
  note right of RELEASED
    the units go back to stock_available
    safe to repeat
  end note
```

Who gives the unit back? Not the shopper, who will not return. A periodic job releases expired reservations, and the purchase itself also checks the expiry. Both are safe to repeat.

### When to reserve

| Reserve at the cart | Reserve at payment |
|---|---|
| Kind to the shopper | Stock stays free |
| Blocks stock for people who never buy | A shopper can lose the item at the last second |

For Northside Market we reserve **when checkout starts**: a middle path. It depends on a number we do not have, the share of abandoned carts. If that changes, so does the decision.

## 6. The order as a state machine

An order lives for days: created, paid, prepared in a warehouse, shipped. At every step something can go wrong, and the system must know where the order is. So we store its **state**, and the order is always in exactly one.

```mermaid
stateDiagram-v2
  [*] --> CREATED
  CREATED --> PENDING_PAYMENT: checkout starts, stock reserved
  PENDING_PAYMENT --> PAID: provider confirms
  PAID --> PREPARED: warehouse
  PREPARED --> SHIPPED: carrier
  CREATED --> CANCELLED
  PENDING_PAYMENT --> CANCELLED: payment failed or reservation expired
  PAID --> CANCELLED: refund
  PREPARED --> CANCELLED: refund
  SHIPPED --> [*]
  CANCELLED --> [*]
```

- **Allowed moves:** `CREATED → PENDING_PAYMENT → PAID → PREPARED → SHIPPED`, and `CANCELLED` is reachable from every state before `SHIPPED`.
- **Forbidden moves** matter as much: a shipped order cannot go back to created, a cancelled order cannot become paid. The code refuses them explicitly, because the day a late message arrives, it will try them.
- **Repeating the current state** is a harmless no-op, so a duplicated notification does not break an order.

Each state answers two questions: *what is true right now* and *what should happen next*. A pending-payment order waits for money; a paid order waits for the warehouse. Each transition is a small local transaction that stores the new state and the time.

**Inventory follows the order.** Created: a unit is reserved. Paid: the reservation becomes a sale. Cancelled, or the reservation expired: the unit goes back. Every order must end in a coherent place: if it is paid, the stock was really sold; if it is cancelled, the stock was really returned; never money taken and no unit set aside.

## 7. The domains

We now have a catalog people read, a cart, an inventory with reservations, orders with states, and payments handled outside. Those are **domains**, each with its own rules and pace.

```mermaid
flowchart LR
  subgraph Reads["Read side"]
    CAT["Catalog<br/>read model"]
    SEARCH["Search<br/>database index first"]
  end
  subgraph Buy["Purchase side"]
    CART["Cart<br/>temporary"]
    INV["Inventory<br/>reservations"]
    ORD["Orders<br/>state machine"]
  end
  PAY(["Payment provider<br/>external"])
  CAT --> CART
  SEARCH --> CAT
  CART -->|"start checkout"| INV
  INV -->|"reserved"| ORD
  ORD -->|"charge"| PAY
  PAY -.->|"webhook: succeeded or failed"| ORD
  ORD -->|"paid: confirm, cancelled: release"| INV
  style INV fill:#FFE4D6,stroke:#FF6B0F
  style PAY fill:#16314B,color:#fff
```

- **Each domain owns its data.** Others ask through an interface instead of reaching into its tables (the *database per service* pattern). It does not require separate servers: private tables or a schema per domain are enough, and it does not require microservices either. As we saw in the second chapter, you can have strong boundaries inside one deployable application.
- **The catalog** has the most reads, so it is the first candidate to separate: a read-only copy shaped for browsing keeps page reads away from the purchases database. The same database is simple and fine for a long time; a separate read service takes load off checkout, but the copy can lag. Separate it when the read load hurts.
- **Search** is a different question from browsing. Start with what the database can do with the right indexes (previous chapter); add a search engine only when the question demands it, and accept the double maintenance.
- **The cart** is temporary and must feel fast. A paper published in 2007 about a key-value store built around a shopping cart says that adding to the cart must never be forgotten or rejected, and it accepts that deleted items can reappear. We take an *idea* from it, not an architecture: for the cart, availability matters more than perfect accuracy, which is the opposite of the stock at purchase. Each piece of data gets the consistency it deserves, and no more.
- **Stock on the page** ("only a few left") can be eventually consistent. The exact check happens later, at the reservation, where the database decides.

```mermaid
sequenceDiagram
  actor S as Shopper
  participant C as Cart
  participant I as Inventory
  participant O as Orders
  participant P as Payment provider
  S->>C: add to cart
  S->>O: start checkout
  O->>I: reserve 1 unit for 10 minutes
  I-->>O: reserved (or sold out)
  O->>O: CREATED to PENDING_PAYMENT
  O->>P: charge, with an idempotency key
  P-->>S: payment page
  P-->>O: webhook: payment succeeded
  O->>I: confirm the reservation
  O->>O: PENDING_PAYMENT to PAID
```

## 8. Payment and failure

### The boundary

We ask an external provider to charge the card and it tells us the result. Two systems must agree about one fact: *was the shopper charged?* Providers model a payment with states too. As one example, a payment object may require a payment method, require an extra action, be processing, succeed or be cancelled, and some methods take days to confirm. The answer is not always instant.

So when do we mark the order as paid? **Not when the shopper's browser says so**: the customer can close the page right after paying. The provider's documentation recommends reacting to its notifications (*webhooks*) when the payment succeeds.

### The failure

**Trigger.** The provider is slow. The shopper waits, nothing seems to happen, and presses **Pay** again.

**What goes wrong.** Two bad outcomes are possible: the shopper is charged twice, or the order stays pending forever because we never learned that the payment went through. The core problem is **ambiguity**: we do not know what happened on the other side.

```mermaid
sequenceDiagram
  actor S as Shopper
  participant O as Orders
  participant P as Payment provider
  participant R as Reconciler
  S->>O: pay
  O->>P: charge, key K
  Note over P: slow, no answer yet
  S->>O: pay again
  O->>P: charge, the same key K
  P-->>O: the saved result of the first request, not a second charge
  Note over O: the order stays PENDING_PAYMENT
  R->>O: find orders pending for too long
  R->>P: what is the status of this payment?
  P-->>R: succeeded
  R->>O: PENDING_PAYMENT to PAID
```

**Detection.** Look for orders in `PENDING_PAYMENT` that are older than they should be: a simple query, run regularly. An old pending order is a question to answer, not a state to ignore.

**Mitigation.**

1. *The state itself.* The order stays `PENDING_PAYMENT` until the provider confirms, and a second click does not create a second order.
2. *An idempotency key.* The same key sent again returns the saved result of the first request instead of charging twice. (The next chapters go deeper.)
3. *Reconciliation.* A job asks the provider about each old pending order and moves it to paid or cancelled according to the answer. Notifications can arrive twice or late, so the transition must be safe to repeat.

**Residual risk.** A few cases will need a human to compare records on both sides, and refunds take their own path. We have not removed the ambiguity; we made it visible, bounded and repairable. Also note an edge that the code makes explicit: a payment can succeed *after* the reservation expired. Then `confirm` finds nothing to confirm, and the system must decide between reserving again and refunding.

## 9. Decide and record

| Decision | Option A | Option B | We choose |
|---|---|---|---|
| Reserve | At the cart: kind to the shopper, blocks stock | At payment: stock stays free, the shopper can lose the item last second | At checkout start, revisit with real abandonment data |
| Catalog | Same database: simple | Separate read service: takes load off checkout, the copy can lag | Same database until reads hurt |
| Stock shown | Eventual: fast | Exact everywhere: slower | Eventual on the page, exact at the reservation |

**The record (ADR-001):**

- **Title:** Model the order as an explicit state machine, with conditional stock reservation.
- **Context:** a read-heavy store, money involved, an external payment provider.
- **Decision:** a conditional `UPDATE`, reservations that expire, and reconciliation of old pending orders.
- **Consequences:** more states to maintain, and a manual path for rare cases.

**Revisit when:** reads make checkout slow and the catalog needs its own service; abandoned carts block too much stock; or one purchase must span several services, which takes us to sagas in a later chapter.

**The method, again:** understand what to improve; build the simplest design; find where it breaks; compare trade-offs; test a failure; record the decision.

So, how do you avoid selling what you do not have, without slowing the store down? **You let the database enforce the rule at the exact moment of the sale, you model the order as states, and you treat every message from outside as something that can be late or repeated.**

## 10. Check yourself

1. Two shoppers read a stock of one at the same time. Why can both checks pass, and what is this kind of bug called?
2. Why does `UPDATE ... SET stock = stock - 1 WHERE stock >= 1` fix it? How does the application know who won?
3. A reservation lasts ten minutes. Name two mechanisms that give the units back when nobody returns.
4. List two forbidden moves of the order state machine, and say why the code should refuse them even if "nobody would do that".
5. A payment notification arrives twice. What should happen to the order, and why?
6. Name one piece of data that may be eventually consistent in this store and one that may not.
7. The provider is slow and the shopper presses Pay again. Name three mechanisms that keep the shopper from being charged twice or left in limbo.

<details>
<summary>Answers</summary>

1. Both read before either changed anything, so both see one. The gap between *check* and *change* is a race condition.
2. The condition and the change are one statement, so there is no gap. The second statement waits, then re-checks the condition on the updated row. The number of rows changed tells the application: one means we got it, zero means sold out.
3. A periodic job that releases expired reservations, and a check of the expiry when the purchase confirms the reservation.
4. For example `SHIPPED → CREATED` and `CANCELLED → PAID`. A late or duplicated message will eventually try them, and silently accepting them would break the coherence of money and stock.
5. The second one is a no-op: the order is already `PAID`. Transitions must be safe to repeat.
6. May be late: the stock shown on the product page (or the cart). Must be exact: the stock at the moment of the reservation.
7. The explicit state (`PENDING_PAYMENT` until the provider confirms), an idempotency key, and reconciliation of old pending orders.

</details>

## 11. The code, explained

The project in [`code/`](code) has two parts: **SQL scripts you run against PostgreSQL** and a small **Java 21 / Spring Boot 4.1.3** application with the inventory, the order state machine and the payment boundary.

### Layout

```text
code/
├─ docker-compose.yml          PostgreSQL 17 with the schema
├─ sql/
│  ├─ 01-schema.sql            product (CHECK stock >= 0), customer_order, reservation, partial indexes
│  └─ race.sh                  two concurrent buyers: the naive version oversells, the conditional UPDATE does not
├─ pom.xml                     Spring Boot 4.1.3, Java 21
└─ src/
   ├─ main/java/.../order/     OrderStatus (the table of allowed moves), Order, Reconciler, OrderRepository
   ├─ main/java/.../inventory/ StockRepository (reserve, confirm, release), ReservationSweeper, InventoryController
   ├─ main/java/.../payment/   PaymentProvider (the boundary), PaymentStatus, IdempotentCharges
   └─ test/java/.../           OrderStatusTest, ReconcilerTest, IdempotentChargesTest, StockRepositoryIT (Testcontainers)
```

### Reproduce the race

```bash
cd code
docker compose up -d
./sql/race.sh
```

The script runs two buyers at the same time against one item, first with *check, then change* (and a one-second gap to make the race certain), then with the conditional `UPDATE`. You should see the naive version end with `stock = -1` and two sales, and the conditional version end with one buyer who got the item, one who was told it was sold out, and `stock = 0`.

### The conditional reservation

`StockRepository.reserve` runs the conditional `UPDATE` and, only if one row changed, inserts the reservation with `now() + ttl` as its expiry, in one transaction. Zero rows changed becomes a `SoldOutException`, which the controller maps to `409 Conflict`. `confirm`, `releaseOrder` and `releaseExpired` are written so that repeating them changes nothing the second time. The schema also has a `CHECK (stock_available >= 0)`: it is the last line of defence that turns a bug into an error, never a substitute for the conditional update.

### The state machine

`OrderStatus` holds the table of allowed moves, and everything not listed is forbidden. `Order.moveTo` returns `true` when the state changed, `false` when it was already there (a repeated message), and throws `IllegalTransitionException` for a forbidden move. In the database, `OrderRepository.move` adds a compare-and-set (`WHERE status = :from`), so two late messages cannot both win.

### The payment boundary

`PaymentProvider` is an interface, so the provider can be replaced by a fake in tests. `Reconciler` takes the orders that have been `PENDING_PAYMENT` for longer than a threshold, asks the provider, and moves them to paid or cancelled (releasing the stock). `IdempotentCharges` shows the idea of an idempotency key in memory; a real system stores the result durably, expires keys, and rejects a key reused with different parameters.

### Run the tests

```bash
mvn test
```

`OrderStatusTest`, `ReconcilerTest` and `IdempotentChargesTest` need nothing else. `StockRepositoryIT` starts a real PostgreSQL with Testcontainers (it needs Docker) and fires twenty concurrent buyers at a stock of five: exactly five succeed, fifteen are told it sold out, and the stock ends at zero.

### What this project leaves out

Carts, search, a real payment integration (webhook signature verification, retries), refunds, authentication, database migrations (use Flyway or Liquibase), and the saga that would coordinate several services. The checkout endpoint creates the order, reserves the stock and moves the state in separate steps; a production system would make that atomic or recoverable. They are deliberately missing so the focus stays on the idea of this chapter.

## 12. References

- DeCandia et al., *Dynamo: Amazon's Highly Available Key-value Store*, SOSP 2007 (the shopping cart discussion). Cited as a historical reading, not as a description of any current architecture.
- Stripe documentation, *How Payment Intents and Setup Intents work*, *Payment status updates* and *Idempotent requests*. One provider used as an example.
- PostgreSQL documentation, *Transaction Isolation* (Read Committed).
- C. Richardson, microservices.io: *Pattern: Database per service* and *Pattern: Saga*.
- M. Kleppmann, *Designing Data-Intensive Applications*, chapters 7 and 11–12 (suggested reading; not re-read for this chapter).

The sources were read on 3 December 2026. The claims about reservation with expiry, the order state machine and the trade-offs of when to reserve are design decisions presented with their costs, not facts taken from a source. Nothing here is attributed to any real company's internal systems. Northside Market is fictional, and all figures in this chapter are illustrative.
