# 06 · How Does Netflix Handle Millions of Viewers?

> [![YouTube](https://img.shields.io/badge/-YouTube-FF0000?style=flat-square&logo=youtube&logoColor=white)](https://www.youtube.com/watch?v={{YOUTUBE_VIDEO_ID}}) Written chapter for the video **How Does Netflix Handle Millions of Viewers?** — *System Design: From Developer to Software Architect*, by From Dev to Dev.
> It follows the video in the same order, with more detail, extra diagrams and code you can run.
> Previous: [05 · How Would You Design Amazon?](../05-designing-amazon/README.md) · Next: [07 · How Would You Design Uber?](../07-designing-uber/README.md)

> **Disclaimer.** This is an *illustrative design* for a video-on-demand service with requirements similar to a very large one. It does **not** describe the private architecture of any real company, and the name in the title is only a hook. **Northside Stream** is a fictional service. Every number is an assumption to reason with, not a measurement. The few statements attributed to a real company come from its own public documentation, are marked as such and are dated in the references.

## What you will take away

- Why video is **not served from one central server**: it is prepared once and brought close to the viewer.
- The path of a video: **ingest, encode a quality ladder, cut into segments, write manifests**.
- How **adaptive bitrate** works: the player picks the quality of each segment, and degrades before it stops.
- How a **CDN edge** behaves: hit, miss, hit ratio, layers, filling caches ahead of time.
- The failure of premiere day, the **cold cache** and the thundering herd, and how warming, request collapsing and a shield contain it.
- The split between the **control plane** (few small decisions) and the **data plane** (huge volume of bytes).

## Contents

1. The premiere
2. What streaming needs
3. What success means
4. The simplest design, and where it breaks
5. The video pipeline
6. Manifests and segments
7. Adaptive bitrate
8. CDN and cache behaviour
9. Premiere day: the cold-cache problem
10. Control plane vs data plane
11. Decide and record
12. Check yourself
13. The code, explained
14. References

## 1. The premiere

A new series is published at nine in the evening. Within a minute, a very large number of people press **Play**. Each of them expects the picture to start in a couple of seconds and not to stop. The question for this chapter: **how do you serve the same video to millions of people without the origin falling over?**

The idea in one sentence: *video does not travel from one central server; it is prepared once and brought close to the viewer.*

We use the same method as in the previous chapters: understand what to improve, draw the simplest design, find where it breaks, fix it, test a failure, compare trade-offs and record the decision.

## 2. What streaming needs

A video service does a few different jobs, and they have very different shapes:

| Job | Shape of the traffic |
|---|---|
| Browse the catalog, choose a title | Few, small requests |
| Check who may watch and where | Few, small requests |
| Deliver the video | A huge volume of bytes, for a long time |

A web page is a few hundred kilobytes, fetched once. A film is gigabytes, fetched continuously for two hours. The first kind of work is about **correctness and logic**; the second is about **raw throughput and distance**. Keep this split in mind: it comes back in section 10.

## 3. What success means

Requirements, in the viewer's words:

- **Fast start**: the first frame appears in a few seconds.
- **No interruptions**: a slow moment must not freeze the picture.
- **Efficient use of bandwidth**: the service should not pay for bytes nobody needs.
- **Many kinds of device and network**: a phone on a weak connection and a television on fibre.

Assumptions (all *illustrative*):

| Assumption | Value |
|---|---|
| Titles | 10 000 |
| Qualities per title | 5 |
| Segment length | 4 to 6 seconds |
| Bitrate for a typical stream | 5 Mbps |
| Premiere audience | 1 000 000 viewers at once |
| Origin link | 10 Gbps |

What the numbers mean:

- A 2-hour film at 5 Mbps is 5 Mbit/s × 7 200 s = 36 000 Mbit = 4 500 MB, about **4.5 GB**.
- 1 000 000 viewers × 5 Mbps = 5 000 000 Mbps = **5 Tbps**.
- A 10 Gbps link carries 10 000 Mbps ÷ 5 Mbps = **2 000 viewers**.
- 5 Tbps ÷ 10 Gbps = a gap of about **500×**. No single server or link closes it.

Left out on purpose: DRM, recommendations, and codecs in depth.

## 4. The simplest design, and where it breaks

The simplest design: one server holds the video file and sends it to anyone who asks.

It works for one viewer. It breaks in three ways:

- **Capacity.** The origin link saturates after about 2 000 viewers (section 3).
- **Distance.** Every viewer reaches the same place, however far away. Long paths mean slow starts and more chances of loss.
- **Variety.** One file at one quality fits one kind of device and network. A weak connection gets constant pauses; a strong one gets a worse picture than it could.

The bytes cannot all come from one origin, and one file cannot fit everyone. Two ideas fix this: prepare the video once in a shape that suits everyone, and put copies near the viewers.

## 5. The video pipeline

Before anyone presses Play, the video is **prepared once**:

1. **Ingest**: receive the master file and check it.
2. **Encode** a *quality ladder*: the same video at several resolutions and bitrates.
3. **Segment**: cut each quality into small pieces of a few seconds.
4. **Write manifests**: small text files that list the qualities and the segments.
5. **Store** the result in the origin, ready to be copied to the edges.

```mermaid
flowchart LR
  S[Master file] --> I[Ingest and check]
  I --> E[Encode the quality ladder]
  E --> G[Cut into segments]
  G --> M[Write manifests]
  M --> O[(Origin storage)]
  O --> C[CDN edges]
  C --> P[Player]
```

Do the expensive work once, ahead of time; serve the result many times. This is the same shape as the catalog read model in the previous chapter: the heavy computation does not happen at request time.

**Trade-off: how many qualities.** Few qualities mean less storage and less encoding, but some viewers fit poorly. Many qualities fit more viewers, at a higher cost to produce and store. It is a cost-against-experience decision.

## 6. Manifests and segments

A **segment** is an ordinary file of a few seconds of video, for example `seg-001.ts`. A **manifest** is a small text file that tells the player what exists.

**HLS** (HTTP Live Streaming) is a specification published as an informational RFC (RFC 8216). It uses two kinds of playlist:

- A **Master Playlist** lists the *variant streams*: versions of the same content, each with a `BANDWIDTH`.
- A **Media Playlist** lists the segments of one variant, in order, with `EXT-X-TARGETDURATION` giving the longest segment length.

**MPEG-DASH** is an international standard (ISO/IEC 23009-1). It describes the same idea with an XML document called an MPD. This chapter uses HLS because its playlists are readable text.

This is what the code of this chapter generates (real output, see section 13):

```text
#EXTM3U
#EXT-X-VERSION:3
#EXT-X-STREAM-INF:BANDWIDTH=464000,RESOLUTION=426x240
240p/index.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=1096000,RESOLUTION=854x480
480p/index.m3u8
#EXT-X-STREAM-INF:BANDWIDTH=2628000,RESOLUTION=1280x720
720p/index.m3u8
```

and one media playlist:

```text
#EXTM3U
#EXT-X-VERSION:3
#EXT-X-TARGETDURATION:4
#EXT-X-MEDIA-SEQUENCE:0
#EXT-X-PLAYLIST-TYPE:VOD
#EXTINF:4.000000,
seg-000.ts
#EXTINF:4.000000,
seg-001.ts
...
```

The key consequence: **segments are plain files served over plain HTTP.** No special server is needed to deliver them. Anything that can store and copy files, an ordinary cache included, can deliver video. And every viewer of the same title asks for the *same* small set of files, again and again. That is exactly what a cache is good at.

**Trade-off: segment length.** Short segments let the player adapt quickly, but mean more requests. Long segments mean fewer requests, but a slower reaction. Four to six seconds is an illustrative middle ground. (The RFC also warns that segments longer than the declared target duration can cause playback stalls.)

## 7. Adaptive bitrate

The player, not the server, decides which quality to fetch, **one segment at a time**:

1. Read the master playlist and the media playlist.
2. Download a segment and measure how fast it came.
3. Choose the quality of the *next* segment from that measure and from the **buffer**, the video already downloaded and waiting.

```mermaid
flowchart TB
  subgraph Ladder[Quality ladder, illustrative bitrates]
    direction TB
    R720[720p · about 2.6 Mbps]
    R480[480p · about 1.1 Mbps]
    R240[240p · about 0.5 Mbps]
  end
  M[Measured throughput and buffer] --> D{Player decides per segment}
  D -->|fast and buffer healthy| R720
  D -->|in between| R480
  D -->|slow or buffer nearly empty| R240
```

The rule that matters most: **degrade quality before you stop the picture.** A softer image for a few seconds is better than a frozen screen, which is a reason to leave.

Because the decision lives in the player, the server does not need to know who is slow. Every viewer adapts alone, using ordinary requests for ordinary files. That is what lets the design scale.

## 8. CDN and cache behaviour

A **CDN** (content delivery network) is a set of caches placed near the viewers. Each cache is an **edge**.

- On a **hit**, the edge already holds the segment and answers at once. The origin never knows.
- On a **miss**, the edge asks the origin, answers the viewer and **keeps a copy**. The next viewer gets a hit.

```mermaid
sequenceDiagram
  participant V1 as Viewer 1
  participant V2 as Viewer 2
  participant E as Edge cache
  participant O as Origin
  V1->>E: GET seg-001.ts
  Note over E: miss, nothing stored
  E->>O: GET seg-001.ts
  O-->>E: segment bytes
  E-->>V1: segment bytes (stored)
  V2->>E: GET seg-001.ts
  Note over E: hit
  E-->>V2: segment bytes
```

**Hit ratio** is the share of requests answered without asking the origin. It is *the number to watch*. With an illustrative 99 hits in 100, the origin sees only 1% of the traffic. Popular content stays warm because thousands of nearby viewers keep asking for the same segments; a rarely watched title costs little to fetch, because it is rarely requested.

**Layers.** An optional **shield** cache sits between the edges and the origin. Edges ask the shield; the shield asks the origin. Each layer absorbs requests, so the origin stays protected.

**Filling ahead of time.** Instead of waiting for misses, the service can place segments on the edges before they are requested. As the company's own public documentation describes it, Netflix's Open Connect servers sit inside, or directly connected to, internet provider networks; they are filled during off-peak hours; and models of popularity guide what is placed where (Netflix Newsroom, 2016; Open Connect Overview, undated PDF). This is the company's description of its own system, not something we verified independently. The design idea is general: *fill when the network is quiet, using a prediction of what will be watched.*

**Own network or a third party.** Building your own CDN gives control over placement and a lower cost per byte at very large volume, but needs capital and a team to run it. A third-party CDN is fast to start and cheaper for small traffic, but you depend on someone else. The choice is control and cost against effort and speed.

## 9. Premiere day: the cold-cache problem

**The failure test.** A new episode is published minutes ago. No edge has ever been asked for its segments, so **every cache is cold**.

- **Trigger:** a million viewers press Play. Every request is a miss for the same segments at the same instant.
- **What fails:** the edges all go to the origin at once, a *thundering herd*. The origin link fills up and responses slow down, at the worst moment.
- **What the viewer sees:** a long wait before the first frame, then low quality because the first segments arrived slowly.
- **Detection:** two numbers on a dashboard, **hit ratio** dropping sharply and **startup time** rising.

**Mitigations**, each reduces the problem:

1. **Warm the caches** before the premiere: push the first segments to the edges so the first viewer finds a hit.
2. **Collapse identical requests** (*request collapsing*): while one fetch for a segment is in flight, the other requests for it wait for that single answer. Cache servers offer this, with different names and settings. For example, nginx has `proxy_cache_lock` and `proxy_cache_use_stale updating` (an untested example is in `code/nginx/edge.conf`).
3. **Add a shield** layer: the edges ask the shield, and the shield asks the origin once per segment.

```mermaid
flowchart TB
  subgraph Without[Without request collapsing]
    direction TB
    A1[1 000 viewers, same cold segment] --> A2[1 000 requests to the origin]
    A2 --> A3[(Origin link saturated)]
  end
  subgraph With[With collapsing and a shield]
    direction TB
    B1[1 000 viewers, same cold segment] --> B2[Edge: one request goes up, the rest wait]
    B2 --> B3[Shield: one request to the origin]
    B3 --> B4[(Origin sees one request)]
  end
```

**A second failure: an edge goes down** in the middle of the premiere. The control side notices, and new requests are steered to a healthy edge.

**Residual risk.** Warming costs storage and bandwidth. If we guess the wrong titles, we paid for nothing. A surprise hit that nobody expected can still arrive cold. *We reduce the problem; we do not remove it.*

## 10. Control plane vs data plane

The system splits in two:

- The **control plane** decides: which titles exist, who may watch, which edge should serve this viewer, which manifest to hand out. It handles few, small requests and cares about correctness.
- The **data plane** moves the bytes: the pipeline output, the origin, the shield, the edges. It handles a huge volume and cares about throughput and proximity.

```mermaid
flowchart LR
  subgraph Control[Control plane · few small requests]
    direction TB
    CAT[Catalog] --> SES[Session and rights]
    SES --> CH[Choice of edge and manifest]
  end
  subgraph Data[Data plane · huge volume of bytes]
    direction TB
    ORI[(Origin)] --> SH[Shield cache]
    SH --> ED[Edge caches]
  end
  U[Player] -->|which title, which edge?| Control
  Control -->|manifest and edge address| U
  U -->|segments| ED
```

They scale in different ways, so they are separated. Netflix describes its own system in these terms in its public Open Connect documentation: a control plane that decides which server a client uses, and a data plane of servers that store and deliver the files. We borrow the vocabulary, not the details.

## 11. Decide and record

Trade-offs we compared:

| Decision | Option A | Option B | What decides |
|---|---|---|---|
| Qualities | Few | Many | The viewer's experience against storage and encoding cost |
| Segment length | Short | Long | Fast adaptation against fewer requests |
| CDN | Our own | A third party | Control and cost per byte against effort and speed |

**ADR-001 · Prepare video once as segments and serve it from the edge**

- **Context.** Very large audience, spiky demand, a scarce origin.
- **Decision.** A quality ladder, short segments, an adaptive player, caches with request collapsing, and warming before premieres.
- **Consequences.** (+) The origin sees a small part of the traffic; viewers adapt alone. (−) Storage cost; a more complex pipeline.
- **Revisit when.** Live events (the video does not exist in advance); a catalog that outgrows warming (warming everything costs too much); cost per byte justifies building our own network.

## 12. Check yourself

1. Why can one origin server not serve a premiere to a million viewers? Use the numbers of section 3.
2. Name the four steps of the video pipeline.
3. What is the difference between a Master Playlist and a Media Playlist?
4. Who decides the quality of the next segment, and from which two inputs?
5. What is a hit ratio, and why is it the number to watch?
6. Describe the thundering herd on premiere day and two mitigations.
7. Give one reason to separate the control plane from the data plane.

<details>
<summary>Answers</summary>

1. A million viewers at 5 Mbps need about 5 Tbps; a 10 Gbps link carries about 2 000 of them. The gap is about 500×.
2. Ingest, encode a quality ladder, segment, write manifests.
3. The Master Playlist lists the variants (qualities) with their bandwidth. A Media Playlist lists the segments of one variant in order.
4. The player, from the throughput measured on the last segment and from the buffer.
5. The share of requests answered by the edge without asking the origin. When it is high, the origin sees little traffic; when it drops, the origin is about to be hit.
6. Every cache is cold and a million first requests for the same segments reach the origin at once. Mitigations: warm the caches, collapse identical requests, add a shield.
7. They scale differently: the control plane needs correctness on small requests, the data plane needs raw throughput and proximity.

</details>

## 13. The code, explained

```text
code/
├─ hls/
│  ├─ make-hls.sh      ffmpeg: 3 qualities, 4 s segments, media and master playlists
│  ├─ serve.sh         serves the package as plain static files (JDK jwebserver)
│  └─ verify.sh        fetches master, playlists and every segment over HTTP
├─ nginx/edge.conf     example edge cache with request collapsing (NOT run)
├─ pom.xml             Java 21, Spring Boot 4.1.3 parent (tests only)
└─ src/
   ├─ main/java/.../stream/{Rendition, AbrSelector, EdgeCache}.java
   └─ test/java/.../stream/{AbrSelectorTest, EdgeCacheTest}.java
```

### Build and serve a package

Needs `ffmpeg`, `ffprobe` and a JDK 18 or newer (for `jwebserver`).

```bash
cd code/hls
./make-hls.sh          # about 15 seconds; writes ./out
./serve.sh &           # http://127.0.0.1:8080/master.m3u8
./verify.sh
```

`make-hls.sh` generates a 24-second test pattern (no real film needed), encodes it at 240p, 480p and 720p with a keyframe at every segment boundary (so the player can switch at any boundary), cuts 4-second segments and writes the playlists. `BANDWIDTH` is video plus audio bitrate, in bits per second.

`verify.sh` behaves like a very simple player: it reads the master playlist, then each media playlist, then downloads every segment. Output of a real run:

```text
240p: target duration 4s, 6 segments, 1525620 bytes
480p: target duration 4s, 6 segments, 3440588 bytes
720p: target duration 4s, 6 segments, 8118404 bytes
```

Note how the sizes follow the ladder: more quality, more bytes per segment. The result is only plain files, which is the point of section 6. To watch it, open the master URL in a player that understands HLS (for example VLC); we did not test a particular player.

### Choose a quality: `AbrSelector`

`next(measuredThroughput, buffered)` returns the quality for the next segment. If the buffer is below a threshold it returns the lowest rung (degrade, do not stop). Otherwise it returns the best rung whose bandwidth fits inside a safety share (here 80%) of the measured throughput. Real players use more elaborate rules; this is the idea.

### A cache with request collapsing: `EdgeCache`

`EdgeCache` stores segments and counts origin fetches and hits. With `collapsing = false`, concurrent requests for a cold segment each go to the origin. With `collapsing = true`, the first request claims the fetch and the others wait for its result. `EdgeCacheTest` sends 200 simultaneous viewers at one cold segment through a 200 ms origin. Real result: **200 origin fetches without collapsing, 1 with it.**

### Run the tests

```bash
cd code
mvn test
```

### What was and was not run

- The ffmpeg script, the static server and `verify.sh` were run for real (ffmpeg 6.1.1, JDK 21 `jwebserver`).
- The Java classes and their 8 tests were compiled and run with plain `javac` and a minimal stand-in for JUnit. **`mvn test` with Spring Boot 4.1.3 was not run** in the environment where this chapter was written.
- `nginx/edge.conf` was **not** run.
- No video player was used to watch the stream.

### What this project leaves out

DRM, live streaming, real encoding settings, a real origin, cache eviction (the toy cache never evicts), `Cache-Control` headers, and authentication of segment URLs.

## 14. References

- R. Pantos, W. May, *HTTP Live Streaming*, RFC 8216, August 2017. An informational RFC, not an Internet standard.
- ISO/IEC 23009-1, *Dynamic adaptive streaming over HTTP (DASH)*, Part 1: media presentation description and segment formats. Revised several times; no edition is cited.
- K. Florance, *How Netflix Works With ISPs Around the Globe to Deliver a Great Viewing Experience*, Netflix Newsroom, 17 March 2016. The company's own description of its system; figures are from 2016 and not independently verified.
- Netflix, *Open Connect Overview* (PDF, undated). The company's own description.
- Unified Streaming, *Herd that* (blog post on the thundering herd and origin shield caches). A vendor blog.
- NGINX blog, talk on caching (use of `proxy_cache_use_stale updating`). The directive `proxy_cache_lock` is documented in the nginx reference; the example configuration here was not run.

The sources were read on 4 December 2026. The claims about the quality ladder, segment length, warming and the trade-offs are design decisions presented with their costs, not facts taken from a source. Nothing here describes any real company's internal systems beyond what that company states publicly and is cited above. Northside Stream is fictional and every number is illustrative.
