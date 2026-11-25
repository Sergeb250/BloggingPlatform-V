# Phase V explained

What was built in Phase V, phase by phase: **what** each piece of code does, **where** it is, and **why** it is
there. One file per phase, one phase per user story (the plan is in [`phases.md`](../../phases.md)).

| # | Phase | Story | Explained in |
|---|---|---|---|
| 1 | Find the bottlenecks | 1.1 | [phase-1-find-the-bottlenecks.md](phase-1-find-the-bottlenecks.md) |
| 2 | Bottleneck report | 1.2 | [phase-2-bottleneck-report.md](phase-2-bottleneck-report.md) |
| 3 | Async request handling | 2.1 | [phase-3-async-request-handling.md](phase-3-async-request-handling.md) |
| 4 | Concurrent API tests | 2.2 | [phase-4-concurrent-api-tests.md](phase-4-concurrent-api-tests.md) |
| 5 | Thread-safe data structures | 3.1 | [phase-5-thread-safe-data-structures.md](phase-5-thread-safe-data-structures.md) |
| 6 | Thread pool tuning | 3.2 | [phase-6-thread-pool-tuning.md](phase-6-thread-pool-tuning.md) |
| 7 | Faster retrieval and sorting | 4.1 | [phase-7-faster-retrieval-and-sorting.md](phase-7-faster-retrieval-and-sorting.md) |
| 8 | Measure the algorithm gains | 4.2 | [phase-8-algorithm-gains.md](phase-8-algorithm-gains.md) |
| 9 | Runtime metrics | 5.1 | [phase-9-runtime-metrics.md](phase-9-runtime-metrics.md) |
| 10 | Final evidence and report | 5.2 | [phase-10-final-evidence.md](phase-10-final-evidence.md) |

---

## Baseline and "after": what they are

**Baseline** = how fast the application was **before** Phase V. It is the Phase IV code (commit `0e87933`, the last
commit before Phase V) measured under load. It is the "before" picture: every later number is compared with it, so
an optimization is only called an improvement if it beats the baseline under the same conditions.

**After** = the same measurement on the Phase V code (the optimized application).

Both were measured the **same way**, so that the only difference is the code:

| Kept the same | Value |
|---|---|
| Machine | one laptop: Intel Core i7-10510U (4 cores / 8 threads), 32 GB RAM, Windows 11; JMeter, the app and MySQL on it |
| Database | `blog_db`: 99,998 posts, 395,944 comments, 200,423 reviews, users `perfuser1` … `perfuser1000` |
| Load | JMeter plan [`Docs/perf/blog-load.jmx`](../perf/blog-load.jmx): each virtual user logs in once, then loops over 10 read endpoints with a 1–2 s pause before each request |
| Levels | 100, 500 and 1,000 users; ramp-up 120 s; 300 s per run |
| JVM | Temurin JDK 25, the same start command, port 8081, JMX on 9010 for VisualVM |

### How they were obtained

1. Two jars were built: `blog-baseline.jar` from commit `0e87933` (Phase IV) and `blog-optimized.jar` from the
   Phase V code. Running jars (not the IDE) gives production-like speed.
2. For each jar and each level (100 / 500 / 1,000 users):
   - start the jar with JMX enabled (README, section 7, step 2);
   - run JMeter in command-line mode: `.\Docs\perf\run-load.ps1 -Users 1000 -RampUp 120 -Duration 300 -Port 8081 -Name baseline-1000`
     (the "after" runs were named `after-100`, `after-500`, `after-1000`);
   - at the same time: `sample-resources.ps1` records the CPU of the app, MySQL and the machine, heap and threads
     every ~6 s; VisualVM shows Monitor, Threads and Sampler (screenshots taken during the run); one
     `jcmd <pid> Thread.print` thread dump 150 s into the run shows what every request thread is doing.
3. JMeter writes a `.jtl` file (one line per request) and its HTML dashboard; the reports read those files.

### Where the results are

| What | File |
|---|---|
| Baseline report (before only, the bottlenecks) | [`Docs/perf/baseline-report.html`](../perf/baseline-report.html) |
| Final report (before vs after) | [`Docs/perf/final-report.html`](../perf/final-report.html) |
| JMeter dashboards, before | [`baseline-100`](../perf/jmeter/baseline-100/index.html), [`baseline-500`](../perf/jmeter/baseline-500/index.html), [`baseline-1000`](../perf/jmeter/baseline-1000/index.html) |
| JMeter dashboards, after | [`after-100`](../perf/jmeter/after-100/index.html), [`after-500`](../perf/jmeter/after-500/index.html), [`after-1000`](../perf/jmeter/after-1000/index.html) |

### The result in one table

| Users | Requests / s before → after | Average response before → after | Failed before → after | MySQL CPU before → after |
|---:|---|---|---|---|
| 100 | 25.7 → **53.1** | 1.6 s → **6 ms** | 0% → 0% | 56% → **0.3%** |
| 500 | 28.6 → **266.4** | 12.0 s → **4 ms** | 4.5% → **0%** | 62% → **1.3%** |
| 1,000 | 40.6 → **530.6** | 17.4 s → **5 ms** | 21% → **0%** | 64% → **2.7%** |

Why "requests / s" grows with the users after Phase V: every user pauses 1–2 s between requests, so 1,000 users can
ask for at most ~670 requests per second. After Phase V the server answers in a few milliseconds and keeps up with
all of them; before, the requests queued and the throughput stayed around 26–41 per second whatever the load.

---

## Where the code is

```
src/main/java/com/blogPlatform/III/blog
├── config/AsyncConfig.java, AsyncProperties.java   the three thread pools                       (phase 3, 6)
├── service/StatsService.java                       5 statistics queries in parallel             (phase 3)
├── controller/StatsController.java                 async controller (CompletableFuture)         (phase 3)
├── notification/                                   events, @Async notifications, inbox          (phase 3, 5)
├── controller/NotificationController.java          GET / DELETE /api/notifications              (phase 3)
├── activity/PostViewCounter.java                   views: ConcurrentHashMap + LongAdder         (phase 5)
├── activity/TrendingService.java, TopK.java        trending index, min-heap top k               (phase 5, 7)
├── config/CacheConfig.java                         the new caches                               (phase 7)
├── service/PostService.java, CommentService.java   @Cacheable(sync = true), evictions           (phase 7)
├── service/ContentModerator.java                   adaptive whole-word moderation               (phase 7)
├── aop/PerformanceAspect.java, MetricsReporter.java  Micrometer timers, logs/metrics.log         (phase 9)
src/main/resources
├── application.properties                          pool sizes, flush interval, Actuator         (phase 3, 6, 9)
└── logback-spring.xml                              AsyncAppender, metrics.log                   (phase 9)
Docs/perf                                           JMeter plans, scripts, reports               (phase 1, 2, 4, 6, 10)
```
