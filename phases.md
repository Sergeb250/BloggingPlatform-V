# Blogging Platform V – Implementation Phases

Phase V makes the secured Phase IV API faster under load: profiling, async programming, thread safety, DSA
optimizations and before/after metrics.

One phase per user story of the project brief. Reports (HTML), JMeter plans and scripts: [`Docs/perf`](Docs/perf).
Each epic is explained with diagrams (what, where, how, why) in one PDF per epic in
[`Docs/explained`](Docs/explained/README.md); the code is in 8 commits, listed in the
[README, section 11](README.md#11-commits-and-history).

| # | Phase | User story | Status | Result |
|---|---|---|---|---|
| 1 | Find the bottlenecks | 1.1 | Done | baseline at 100 / 500 / 1,000 users |
| 2 | Bottleneck report | 1.2 | Done | [baseline-report.html](Docs/perf/baseline-report.html) |
| 3 | Async request handling | 2.1 | Done | async stats (`CompletableFuture`), 2 bounded thread pools |
| 4 | Concurrent API tests | 2.2 | Done | 2,000 concurrent comments, 0 lost; average 17.4 s → 5 ms at 1,000 users |
| 5 | Thread-safe data structures | 3.1 | Done | concurrent caches with `sync = true`; `ThreadSafetyTest`, `ConcurrentWritesTest` |
| 6 | Thread pool tuning | 3.2 | Done | 8 saturation runs: Tomcat 200 + 20 connections |
| 7 | Faster retrieval and sorting | 4.1 | Done | caches with `sync`, `GROUP BY` counts, top-k heap (security report), adaptive post moderation |
| 8 | Measure the algorithm gains | 4.2 | Done | stats 2.2×, top 5 of 100,000 counters 41×, moderation up to 6.4× |
| 9 | Runtime metrics | 5.1 | Done | Actuator, Micrometer, `logs/metrics.log`, profiling workflow in the README |
| 10 | Final evidence and report | 5.2 | Done | [final-report.html](Docs/perf/final-report.html), Postman collection |

---

## Phase 1 – Find the bottlenecks

**Story 1.1:** *identify the performance bottlenecks of the secured backend.*

**Tasks**
- [x] Load test data: a one-shot seeder run once on `blog_db`, then removed (with the Phase III seed: ~100k posts,
      ~396k comments, ~200k reviews; users `perfuser1`…`perfuser1000`)
- [x] Load with JMeter (`Docs/perf/blog-load.jmx`, run by `Docs/perf/run-load.ps1`) at 100, 500 and 1,000 users on the
      post list / feed, comment pages and `/api/stats`, against the Phase IV code as a jar (commit 0e87933)
- [x] Profile with VisualVM over JMX (Monitor, Threads, Sampler captured during each run), a `jcmd` thread dump per run
      and a CPU / memory sampler (`Docs/perf/sample-resources.ps1`)
- [x] Record the baseline: latency, throughput and errors per endpoint; CPU of the app, MySQL and the machine; heap; threads

**Done when:** the slow operations are known and the baseline numbers are written down.

---

## Phase 2 – Bottleneck report

**Story 1.2:** *a bottleneck report so optimization is backed by data.*

**Tasks**
- [x] `Docs/perf/baseline-report.html`: response latency, thread usage and memory footprint per load level and endpoint
- [x] VisualVM screenshots of every level (Monitor, Threads, Sampler, hot spots); JMeter's HTML dashboards (`Docs/perf/jmeter`)
- [x] The bottlenecks to optimize highlighted: B1 connection pool and MySQL CPU, B2 statistics, B3 popular-posts cache
      stampede, B4 uncached list queries

**Done when:** the report shows, with numbers and screenshots, which operations to optimize.

---

## Phase 3 – Async request handling

**Story 2.1:** *async request handling so the API answers faster and scales under concurrent use.*

**Tasks**
- [x] Two bounded `ThreadPoolTaskExecutor`s (`AsyncConfig`): analytics, async web; `CallerRunsPolicy` when full,
      graceful shutdown, sizes in `app.async.*`
- [x] Analytics: `/api/stats` runs 5 independent queries in parallel with `CompletableFuture` (instead of 8 in a row),
      with a timeout; the controller returns a `CompletableFuture` (the request thread is released); cached 30 s with
      `sync = true`
- [x] Tests: `StatsTest`, `ApiTest` (the async dispatch)

**Done when:** `/api/stats` answers faster than in the baseline, without holding a request thread while its queries run.

---

## Phase 4 – Concurrent API tests

**Story 2.2:** *test concurrent API calls for stability and responsiveness under load.*

**Tasks**
- [x] Many simultaneous requests with JMeter: the same read plan as the baseline at 100 / 500 / 1,000 users
- [x] Concurrent writes with JMeter (`Docs/perf/blog-writes.jmx`, `run-writes.ps1`): many users comment on one post at
      once; comments counted before and after
- [x] `ConcurrentWritesTest`: 200 comments from 20 threads → 200 saved; 10 parallel edits →
      1 saved, 9 conflicts; 10 identical reviews → 1 stored
- [x] Compare the average response time with the baseline: 17.4 s → 5 ms at 1,000 users, failures 21% → 0% (final report)

**Done when:** the load test passes with no errors or lost data, and the average response time is lower than the baseline.

---

## Phase 5 – Thread-safe data structures

**Story 3.1:** *thread-safe data structures for reliable concurrent operations on posts and comments.*

**Tasks**
- [x] Shared post and comment caches: Caffeine maps (built on `ConcurrentHashMap`) with `@Cacheable(sync = true)`, so
      one thread computes a missing page while the others for the same key wait
- [x] Existing shared state reused, not rebuilt: `ConcurrentHashMap` + `AtomicLong` security counters,
      `ConcurrentHashMap` + `ConcurrentLinkedDeque` login windows, the session registry (Phase IV); `synchronized`
      `MetricsReporter` (Phase V)
- [x] Concurrent tests with an `ExecutorService` + `CountDownLatch` start gate, each repeated 5 times (`ThreadSafetyTest`):
      32 threads miss the same post page and comment page at once → one database computation, the same page for all
- [x] Posts and comments written by many threads at once (`ConcurrentWritesTest`): nothing lost, nothing overwritten

**Done when:** the concurrent tests pass repeatedly with no race condition or lost update.

---

## Phase 6 – Thread pool tuning

**Story 3.2:** *tune thread pools so throughput is maximized without overloading resources.*

**Tasks**
- [x] Saturation tests (1,000 users, no pause): Tomcat threads 50 / 200 / 400, database connections 10 / 20 / 40, virtual
      threads, a repeat and an accept-count variant; CPU and memory sampled for each
- [x] Statistics pools: analytics 5 / 5 (one thread per parallel query), async web 8 / 16
- [x] Best configuration in `application.properties` with its reason: 200 threads, 20 connections (2,568 req/s)

**Done when:** a table shows the tested configurations and justifies the chosen one.

---

## Phase 7 – Faster retrieval and sorting

**Story 4.1:** *faster data retrieval and sorting for high-traffic endpoints (feeds, trending posts).*

**Tasks**
- [x] Sorting: the security report's top 5 endpoints and users with a min-heap of 5 (`TopK`, `PriorityQueue`):
      O(n log k) instead of sorting every counter (one per user)
- [x] Searching: post moderation on whole words; a vectorized scan for short word lists, a `HashSet` walk from 100
      words (measured break-even)
- [x] Caches for the hot list reads (post list, summaries, search, comment pages, statistics), `sync = true` on every hot
      cache (no stampede), emptied by the writes that change them
- [x] Filtering / counting: counts in one query (posts by status with `GROUP BY`, reviews count + average)

**Done when:** the optimized endpoints are measurably faster than before.

---

## Phase 8 – Measure the algorithm gains

**Story 4.2:** *measure and show the effect of the algorithmic optimizations.*

**Tasks**
- [x] `AlgorithmBenchmarkTest` (opt-in): moderation at 3 … 1,000 banned words, top 5 of 1,000 and of 100,000
      counters (sort vs heap)
- [x] `StatsBenchmarkTest` (opt-in): statistics, 8 sequential vs 5 parallel queries on the seeded database
- [x] Before / after tables and charts in the final report (section 7)

**Done when:** every optimization from Phase 7 has a before and an after number.

---

## Phase 9 – Runtime metrics

**Story 5.1:** *collect and watch runtime metrics under stress.*

**Tasks**
- [x] Spring Boot Actuator + Micrometer: request percentiles, thread pools, connection pool, caches, JVM;
      `/actuator/health` public, the rest ADMIN only (`ActuatorTest`)
- [x] A timer per service / repository method (`PerformanceAspect`); one summary line per minute in `logs/metrics.log`
      (`MetricsReporter`); access log written off the request thread (`AsyncAppender`)
- [x] Profiling workflow in the README (section 7)

**Done when:** the metrics can be read during a load test, and the README explains how to profile.

---

## Phase 10 – Final evidence and report

**Story 5.2:** *tangible evidence that the improvements are real.*

**Tasks**
- [x] `Docs/perf/final-report.html`: before / after at every load level, VisualVM screenshots of both, tables and charts
- [x] Methodology for testing and measuring (final report, section 1; README section 7)
- [x] Postman collection `postman/blog-platform-V-performance.postman_collection.json` (hot endpoints with time
      limits, the health check)
- [x] `mvnw test` green: 240 tests, 2 opt-in benchmarks skipped

**Done when:** the report proves each improvement with data, and the Postman collection runs without failures.
