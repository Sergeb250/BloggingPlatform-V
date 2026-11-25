# Phase 6 – Thread pool tuning (story 3.2)

> *Tune thread pools so throughput is maximized without overloading resources.*

**In short:** the sizes of the request thread pool (Tomcat), the database connection pool (HikariCP) and the
notification pool were **measured**, one setting at a time, and the best one was written into
`application.properties` with the reason next to it.

---

## 1. Request threads and database connections

**Method:** saturation runs: 1,000 users with **no pause** (`run-load.ps1 -Think 0 -ThinkRandom 0`), 300 s each, on
the Phase V jar, with the CPU and memory sampler. Without pauses the test finds the **maximum** throughput, which is
what a pool size changes. (With the 1–2 s pauses the server is faster than the users, so every setting looks the same.)

| Tomcat threads | DB connections | Requests / s | Average | p99 | Failed | Machine CPU |
|---|---:|---:|---:|---:|---:|---:|
| 200 | 10 | 2,341 | 330 ms | 2,266 ms | 0.95% | 78% |
| **200** | **20** | **2,568** (repeat: 2,379) | **314 ms** | **1,397 ms** | **0%** | **68%** |
| 200 | 40 | 2,033 | 382 ms | 1,297 ms | 0% | 84% |
| 50 | 20 | 2,118 | 356 ms | 728 ms | 0% | 79% |
| 400 | 20 | 2,078 | 355 ms | 1,960 ms | 1.17% | 87% |
| virtual threads | 20 | 1,823 | 446 ms | 2,958 ms | 0% | 91% |

(Also tried: a keep-alive / accept-count variant, 2,329 req/s, no gain.)

**Chosen: 200 threads, 20 connections.**

**Where:** [`application.properties`](../../src/main/resources/application.properties)

```properties
server.tomcat.threads.max=200
spring.datasource.hikari.maximum-pool-size=20
```

**Why:**
- **10 connections** (Phase IV): fewer requests and queueing when a cache entry has to be computed.
- **40 connections:** 18% fewer requests. More queries at the same time only compete for MySQL's CPU; a small,
  bounded pool in front of the database (about 2–3 connections per CPU core) beats a big one.
- **50 threads:** the best p99 and the least memory, but 14% fewer requests.
- **400 threads:** more memory and context switching, some refused connections, no gain.
- **Virtual threads:** the fewest requests and the worst p90 / p99 here: nothing limits how much work runs at once.
- The two runs of 200 / 20 differ by ~8%: that is the run-to-run noise on this laptop, smaller than the gaps above.

## 2. The notification pool

**Method:** concurrent writes ([`blog-writes.jmx`](../perf/blog-writes.jmx)): 200 users × 10 comments on one post at
once, each notification delivery taking 200 ms (a slow e-mail service), with three pool sizes.

| Core / max threads | Comments saved / lost | Comment request average | Last notification after the load ended |
|---|---|---:|---:|
| 1 / 1 | 2,000 / 0 | 378 ms | 208.9 s |
| 2 / 4 | 2,000 / 0 | 258 ms | 49.7 s |
| **8 / 16** | **2,000 / 0** | **205 ms** | **11.5 s** |

**Chosen: 8 core / 16 max threads, queue 1,000** (`app.async.notifications.*`).

**Why:** a delivery is mostly **waiting** (I/O), so a waiting thread costs almost nothing and more threads drain the
backlog faster. With too few threads the queue fills up, and `CallerRunsPolicy` makes the **request** thread deliver
the notification itself: nothing is lost (back-pressure), but every comment request gets slower (378 ms with 1 / 1).

## 3. The other pools

| Pool | Size | Why |
|---|---|---|
| analytics | 5 / 5, queue 100 | exactly the 5 parallel statistics queries; each takes a connection, so it must stay well below the 20 connections |
| web (async controllers) | 8 / 16, queue 200 | the statistics endpoint is cached, so its async work is short |

## Where the evidence is

The final report, section 6: [`Docs/perf/final-report.html`](../perf/final-report.html). Raw runs in
`target/perf-results/tune-*` (not committed: large `.jtl` files).
