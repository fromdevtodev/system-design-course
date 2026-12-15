# 08 · How Would You Build WhatsApp?

> [![YouTube](https://img.shields.io/badge/-YouTube-FF0000?style=flat-square&logo=youtube&logoColor=white)](https://www.youtube.com/watch?v=qCSws3J7wIM) Written chapter for the video **How Would You Build WhatsApp?** — *System Design: From Developer to Software Architect*, by From Dev to Dev.
> It follows the video in the same order, with more detail, extra diagrams and code you can run.
> Previous: [07 · How Would You Design Uber?](../07-designing-uber/README.md) · Next: 09 · How Would You Design a Notification System? _(planned)_

> **Disclaimer.** This is an *illustrative design* for a messaging service with requirements similar to a very large one. It does **not** describe the private architecture of any real company, and the name in the title is only a hook. **Northside Chat** is a fictional service. Every number is an assumption to reason with, not a measurement. **Nothing in this chapter is attributed to any real messaging company.** End-to-end encryption, calls and media are out of scope and are not described.

## What you will take away

- Why a chat is **reliable delivery over an unreliable network**, and what that asks of the design.
- Why **polling** breaks, and how **persistent connections** and a **presence map** replace it.
- The **mailbox per user** and the rule *store first, forward second, remove only after confirmation*.
- Three **acknowledgements**: sent, delivered, read; and why a status only moves forward.
- **Message ids** created by the sender, and **order per conversation** instead of a global order.
- The mandatory failure: the **confirmation is lost**, the server resends, and the receiver must **ignore repeats**.
- **Groups and fan out**, and the residual risk we accept.

## Contents

1. The message in the tunnel
2. What a chat needs
3. What success means
4. The simplest design, and where it breaks
5. Persistent connections
6. Mailbox per user
7. Acknowledgements
8. Ordering
9. Groups and fan out
10. Duplicates and idempotency
11. Decide and record
12. Check yourself
13. The code, explained
14. References

## 1. The message in the tunnel

You type a message on the subway, press send, and the train enters a tunnel. The signal drops. The message is not on your screen's "delivered" side, and it is not on your friend's phone. The question for this chapter: **how do you make a message arrive once, in a reasonable order, when the network cuts out and phones come and go?**

The idea in one sentence: *give every message an identity and remember it until someone confirms it.*

## 2. What a chat needs

1. **Not lost.** Once the server says it has the message, a crash or a dead phone must not make it disappear.
2. **Not twice.** Networks repeat things; the person must not read the same message twice.
3. **A sensible order** inside a conversation.
4. **Fast** when both people are online.

Out of scope, on purpose: encryption between phones, calls, and photos or files. They are borders of this design and are not described here.

## 3. What success means

All numbers are illustrative.

| Quantity | Assumption |
|---|---|
| Connected users | 100 million |
| Messages per user per day | 40 |
| Messages per day | 4 billion |
| Average rate | 4 billion / 86 400 s ≈ **46 000 messages per second** |
| Peak | 3 × the average ≈ **140 000 messages per second** |
| Connections held by one server | 100 000 |
| Servers just to stay connected | 100 million / 100 000 = **about 1 000** |
| Delivery when the receiver is online | under 1 second |
| Retention of an undelivered message | 30 days |

Messages are small, so bytes are not the problem. The problems are the **number of open connections** and **keeping every message safe until it is confirmed**.

## 4. The simplest design, and where it breaks

The simplest design: the phone sends an ordinary web request; the server inserts a row `(from, to, text)`; the receiver **polls**: every few seconds it asks "anything new for me?".

It works for a few friends, and nobody should be ashamed of starting there. It breaks in four ways:

- **Load.** 100 million phones asking every 5 seconds = **20 million requests per second**, almost all of them answered "nothing new".
- **Delay.** A message can wait almost one polling interval before the receiver even hears of it. Asking more often raises the load; asking less often makes the chat feel slow.
- **Battery.** The phone wakes up constantly to hear nothing.
- **No way to call the phone.** Phones sit behind networks that only let them make the first move, so the server cannot simply "call" them.

Polling pays for waiting with requests. The phone should keep a line open instead.

## 5. Persistent connections

The phone opens a connection and keeps it open; while it is open either side can send at any time. One example is **WebSocket**, defined in RFC 6455 (December 2011, Standards Track): it starts as an HTTP request and then carries messages in both directions over the same TCP connection. It is only an example; long polling or other protocols are possible.

The servers that hold these lines are **connection servers**. They keep lines open, receive what phones send and push what the system gives them. That creates three needs:

- **Presence.** Your friend is connected to one server out of a thousand. A **presence map** says which: `user → connection server`.
- **Routing.** You send on your line; your server finds your friend's server in the map and passes the message there; that server pushes it down their line.
- **Liveness.** A line can die silently (a tunnel). The connection exchanges a small **heartbeat**; when the heartbeats stop, the server drops the line and clears the map entry. A WebSocket Ping can serve as keepalive (RFC 6455, section 5.5.2).

```mermaid
flowchart LR
  PA[Phone A] <-->|open line| CA[Connection server 12]
  PB[Phone B] <-->|open line| CB[Connection server 417]
  CA --> PM[(Presence map<br/>user to server)]
  CB --> PM
  CA --> MS[Message service<br/>numbers and stores]
  MS --> MB[(Durable mailbox<br/>per user)]
  MS -->|find the server| PM
  MS -->|push| CB
```

Notice what a push does **not** prove: that the phone received the message. The line may already be dead. We need a safe place for the message to wait.

## 6. Mailbox per user

Every user has a **mailbox**. When a message arrives for you, the system first **writes it into your mailbox** and only then tries to push it. This is **store and forward**: store, then forward.

- Phone online: the push is immediate.
- Phone offline: the message waits.
- Phone reconnects: the server looks in the mailbox and sends everything still waiting, in order.

A message leaves the mailbox **only when the phone confirms it**, never when it is sent. And the server tells the sender "accepted" **only after** the write to the mailbox: before that moment, the sender must assume nothing was stored.

Where does the mailbox live? In memory it is very fast, but a crash loses everything; on durable storage it survives a crash, but each write takes longer. The code in this chapter keeps it **in memory**, to show the idea; a real one must be durable. After the retention time (30 days here) an undelivered message can be discarded, and a phone that was off longer must catch up another way.

```mermaid
sequenceDiagram
  participant A as Sender phone
  participant S as Message service
  participant M as Mailbox of B
  participant B as Receiver phone
  A->>S: send(id, text)
  S->>M: store envelope (number n)
  S-->>A: sent
  S->>B: push envelope
  B-->>S: ack(id)
  S->>M: remove from mailbox
  S-->>A: delivered
  B->>S: read(id)
  S-->>A: read
```

## 7. Acknowledgements

Looking at a sent message you want to know three things: did the system take it, did it reach the other phone, and did the person open it.

| State | Who confirms it | What it means |
|---|---|---|
| **Sent** | the server | The message is in the durable mailbox. The sender may close the app. |
| **Delivered** | the receiving phone | The message reached the device. Only now can the mailbox drop its copy. |
| **Read** | the receiving app | The person opened the conversation. It can come minutes or days later, or never. |

Many chat apps show these with small marks next to each message (one mark, two marks, a different colour); that is just a way to show the state to the sender.

A message is a small **state machine**: it moves forward and never back. A late "delivered" arriving after "read" changes nothing (`MessageStatus.advance` keeps the furthest state, and a test checks it).

```mermaid
stateDiagram-v2
  [*] --> Sent: stored in the mailbox
  Sent --> Delivered: receiver phone confirms
  Delivered --> Read: receiver opens the chat
  Read --> [*]
```

Confirmations are not free: each is a small message of its own, and with billions of messages a day they add up. Keep them tiny.

## 8. Ordering

### Identity

Every message gets an **id**, and the **sending phone** creates it **before** the first attempt. A long random value works; collisions are unlikely enough to ignore. Why the phone and not the server? Because the phone may have to send the same message twice (it did not hear the answer); if the id came from the server, the second try would look like a brand new message. In the code, `ChatServer.accept` recognises a repeated send by `(conversation, id)` and answers with the same number without writing anything twice.

### Order per conversation, not global

Do we need all messages of the whole system in one order? No: nobody cares whether your message to a friend came before a stranger's message to someone else. What matters is the order **inside one conversation**. The server keeps **one counter per conversation**; each new message takes the next number, and the receiver shows messages by that number.

A global order would force all servers to agree on one counter: waiting, and a bottleneck. A counter per conversation needs only one place to decide, and that place can differ for every conversation.

The numbers also reveal **gaps**. A phone that has seen #4 and then #6 knows #5 is missing; `Receiver` holds #6 back until #5 arrives, then shows both in order.

We promise a **reasonable** order, not a perfect one. In a conversation of two people the counter makes it exact; in very large groups it is harder (next section).

## 9. Groups and fan out

One person writes and fifty receive: the message must reach fifty mailboxes. This multiplication is **fan out**. The simple approach is **fan out on write**: when the message arrives, write a copy into every member's mailbox. Each member then has their own copy, their own confirmations and their own place in their own queue.

```mermaid
flowchart LR
  S[Sender] --> G[Message service<br/>one number for the group]
  G --> M1[(Mailbox ana)]
  G --> M2[(Mailbox leo)]
  G --> M3[(Mailbox mia)]
  G --> M4[(Mailbox sam)]
  M2 -.->|state: delivered| ST[Summary for the sender<br/>least advanced member]
  M4 -.->|state: waiting| ST
```

The costs:

- **Writes.** One message becomes fifty writes; a group of a thousand makes a thousand writes for one sentence. Groups therefore usually have a size limit.
- **Order.** Many people write at once and every member must see the same sequence. One counter per group can do it, but a very busy group makes that counter a hot spot.
- **State.** Every member has their own state. One has it delivered, another still waits. The sender sees a **summary**: in the code, the least advanced member (`ChatServer.summary`).

**Residual risk.** In large and very active groups some members may see messages in a slightly different order, or a little late. We accept it and say so, instead of promising something we cannot deliver.

## 10. Duplicates and idempotency

**The mandatory failure: the confirmation is lost after the message was delivered.**

1. The message reaches the receiving phone and is shown.
2. The phone sends its confirmation. It is lost on the way back.
3. The server sees **nothing**. It cannot tell whether the message or only the answer was lost, so it does the safe thing and **keeps the message in the mailbox**.
4. The phone reconnects. The server finds a message never confirmed and sends it **again**. This is right: losing a message is worse than repeating it.
5. Now the phone holds the same message twice.

**Detection:** the id. The phone remembers the ids it has seen; a message arriving with a known id is a repeat.
**Mitigation:** the phone does **not** show it again, but it **does** send the confirmation again; that is the important part, because only that lets the mailbox drop its copy.

```mermaid
sequenceDiagram
  participant S as Server
  participant M as Mailbox
  participant B as Receiver phone
  S->>B: envelope n=1, id m-1
  B->>B: show m-1, remember id
  B--xS: ack m-1 (lost)
  Note over S,M: no ack: keep m-1 in the mailbox
  B->>S: reconnect
  S->>M: pending messages
  S->>B: envelope n=1, id m-1 (again)
  B->>B: id already seen: do not show
  B->>S: ack m-1
  S->>M: remove m-1
```

This property is called **idempotence**: an operation is idempotent if its effect is the same whether you do it once or several times (MDN defines it this way for HTTP methods). The network gives us **at least once** delivery; idempotent receiving turns it into **once for the person**. We do not claim "exactly once" delivery over a network.

### Retries need care

If a thousand phones fail together and all retry at the same moment, they hit the server together. So each retry waits longer than the last (**exponential backoff**) plus a random amount (**jitter**). The AWS Architecture Blog (M. Brooker, 2015) describes why: without randomness, clients retry in synchronised clusters and collide again. `Backoff.fullJitter` picks a random time between zero and the exponential value.

**Residual risk:** order in very large groups (section 9).

## 11. Decide and record

Trade-offs we compared:

| Decision | Option A | Option B | What decides |
|---|---|---|---|
| Delivery | Polling | Persistent connection | Simplicity against efficiency, at the cost of holding connections |
| Order | Global | Per conversation | The cost of coordination against what is enough |
| Mailbox | In memory | Durable | Latency against losing messages in a crash |

**ADR-001 · Deliver through persistent connections with a durable mailbox per user, and deduplicate by message id**

- **Context.** A huge number of connections over unreliable networks; a message must not be lost, and repeats must not be visible.
- **Decision.** Persistent connections with a presence map; store and forward into a mailbox per user, removed only on confirmation; sent, delivered and read states; ids created by the sender; one counter per conversation; an idempotent receiver; retries with backoff and jitter.
- **Consequences.** (+) A recipient who is offline or in a tunnel still gets the message, once. (−) A heavier write path; connections to hold; harder ordering in large groups.
- **Revisit when.** The durable mailbox write becomes the limit on speed; groups grow so large that fan out on write is too expensive; a phone must catch up after being off longer than the retention time.

## 12. Check yourself

1. Why does polling fail at 100 million phones? Use the numbers of section 4.
2. What does the presence map store, and why is it needed?
3. When is a message removed from the mailbox, and when does the server tell the sender "accepted"?
4. Who confirms *sent*, *delivered* and *read*?
5. Why does the sending phone create the message id?
6. Why a counter per conversation and not one global counter?
7. The confirmation is lost. What does the server do, what does the phone do, and why must the phone confirm again?

<details>
<summary>Answers</summary>

1. 100 million phones asking every 5 seconds is 20 million requests per second, almost all empty, and a message still waits up to an interval.
2. For each user, the connection server that holds their line. Without it the system cannot route a message to the right server out of a thousand.
3. Only when the phone confirms it. The server says "accepted" only after the message is written to the mailbox.
4. Sent: the server. Delivered: the receiving phone. Read: the receiving app.
5. The phone may have to send the same message twice. If the server made the id, the second try would look like a new message; with the sender's id, the server recognises the repeat.
6. A global counter needs every server to agree, which means waiting and a bottleneck. Nobody needs global order; a counter per conversation needs one place to decide.
7. The server cannot tell what was lost, so it keeps the message and resends after reconnection. The phone recognises the id, does not show the message again, and confirms again so the mailbox can drop its copy.

</details>

## 13. The code, explained

```text
code/
├─ pom.xml                Java 21, Spring Boot 4.1.3 parent (tests only)
└─ src/
   ├─ main/java/.../chat/
   │   ├─ Message, Envelope, MessageStatus, Channel
   │   ├─ Mailbox        the mailbox of one user (in memory)
   │   ├─ ChatServer     store and forward, acks, counters, groups
   │   ├─ Receiver       the receiving phone: order, gaps, deduplication
   │   ├─ Backoff        exponential waiting and full jitter
   │   ├─ MiniWebSocketServer   a minimal RFC 6455 server (JDK only)
   │   └─ Simulation     the scenario of the video, with a lossy phone
   └─ test/java/.../chat/{ReceiverTest, ChatServerTest, BackoffTest, MiniWebSocketServerTest}.java
```

### The core: `ChatServer`, `Mailbox`, `Receiver`

`accept(message, recipients)` gives the message the next number of its conversation (or recognises a repeat), writes one copy into **each** recipient's mailbox, and only then tries to push. `connect(user, channel)` sends again everything still pending. `onAck` removes the copy and moves the state to *delivered*. `Receiver.onEnvelope` shows each message once, holds back gaps, and **always returns the id to confirm**.

### Run the simulation

```bash
cd code
mvn -q compile
java -cp target/classes com.fromdevtodev.northside.chat.Simulation
```

Real output (compiled with plain `javac`; the random numbers use a fixed seed):

```text
leo offline, mailbox holds: 3 messages
leo connected, phone showed: [ana:leo #1 Are you free?, ana:leo #2 I am in the metro, ana:leo #3 Call you in ten minutes]
confirmations sent by the phone: 3 (all lost)
mailbox still holds: 3 (never confirmed)
after the resend, phone shows: [ana:leo #1 Are you free?, ana:leo #2 I am in the metro, ana:leo #3 Call you in ten minutes]
repeats ignored by the phone: 3
pushes made by the server: 6 for 3 messages
mailbox now holds: 0
what ana sees for m-3: DELIVERED

retry waits in ms (base 500, cap 30000), attempt 3, five phones:
  without jitter: 4000 4000 4000 4000 4000
  full jitter   : 807 3254 2623 37 2758
```

Six pushes for three messages is the price of "at least once"; the three repeats were ignored, so the person saw each message once.

### A real WebSocket, with no framework

`MiniWebSocketServer` implements just enough of RFC 6455 to be real: the HTTP handshake (`Sec-WebSocket-Accept`), short text frames with client masking, ping and close. It does **not** handle fragmentation, binary frames, payloads of 64 KB or more, extensions, TLS or authentication, and it is not for production. The test connects with the WebSocket **client that ships with the JDK**: Ana sends while Leo is offline, Leo connects and receives the message, drops the line before confirming, reconnects and receives it **again**, confirms, and the mailbox empties. The text protocol is one line per frame: `SEND id|to|text`, `ACK conversation|id`, `READ conversation|id` from the phone; `SENT id|seq` and `MSG conversation|seq|id|sender|text` from the server.

### Run the tests

```bash
cd code
mvn test
```

### What was and was not run

- The Java classes and their **15 tests** (3 in `ReceiverTest`, 8 in `ChatServerTest`, 3 in `BackoffTest`, 1 in `MiniWebSocketServerTest`) were compiled and run with plain `javac` and a minimal stand-in for JUnit. The WebSocket test passed on three consecutive runs. **`mvn test` with Spring Boot 4.1.3 was not run** in the environment where this chapter was written.
- The WebSocket test ran for real over a loopback socket, with the JDK's own client; no browser or phone was used.
- The mailbox is **in memory**; nothing here shows durability across a crash.
- Nothing was measured at scale: the numbers of section 3 are arithmetic on assumptions.

### What this project leaves out

Durable storage, presence shared across many servers, authentication, TLS, end-to-end encryption, media, calls, push notifications to a sleeping phone, a retention job, group membership changes, and a bound on the receiver's list of seen ids (it grows forever here).

## 14. References

- I. Fette, A. Melnikov, *The WebSocket Protocol*, RFC 6455, December 2011. Standards Track. Section 5.5.2 describes Ping as keepalive.
- M. Brooker, *Exponential Backoff And Jitter*, AWS Architecture Blog, 4 March 2015 (updated May 2023). An engineering blog post that names the Full, Equal and Decorrelated Jitter variants.
- MDN Web Docs, *Idempotent* (glossary). Used only for the definition of the term.

The sources were read on 6 December 2026. The mailbox, the acknowledgements, the order per conversation, the fan out and the trade-offs are design decisions presented with their costs, not facts taken from a source. The WhatsApp security whitepaper could not be read with the tool used here and is **not cited**. Nothing here describes any real company's internal systems. Northside Chat is fictional and every number is illustrative.
