# Phase 1 – Find the bottlenecks (story 1.1)

> *Identify the performance bottlenecks of the secured backend.*

**In short:** load the Phase IV application with realistic data and many users, watch it with profiling tools, and
write down where the time goes. No application code changes in this phase: it produces the **baseline** (see
[README](README.md#baseline-and-after-what-they-are)).

---

## 1. Realistic data

| What | Where | Why |
|---|---|---|
| ~100k posts, ~396k comments, ~200k reviews, 1,000 more users (`perfuser1` … `perfuser1000`, password `password123`) | database `blog_db` | Slow queries only show with volume: a `COUNT` or a page query over 50 rows is instant, over 400k rows it is not. |
| A one-shot seeder, run once and then **removed** from the code | not in the repository any more | The data had to be in the same database as the app; a seeder left in the code could run again by mistake. |
| 10 "busy" posts with ~2,000 comments each (ids 50036–50045) | `blog_db` | Comment pages of a popular post are a hot path; page 50 of 2,000 comments tests deep paging. |

## 2. The load: JMeter

| What | Where | Why |
|---|---|---|
| Test plan: each virtual user logs in once (own account, token extracted), then loops over 10 reads: post list, feed, one post, popular, top-rated, summaries, search, comment pages 0 and 50, statistics | [`Docs/perf/blog-load.jmx`](../perf/blog-load.jmx) | The endpoints a reader hits most; each user has its own JWT, like real users. |
| Think time: 1–2 s random pause before each request | `blog-load.jmx` ("Think time before each request") | Real readers pause; without a pause the test measures the maximum throughput instead (used in phase 6). |
| Assertion "Status 200", 30 s timeout | `blog-load.jmx` | A request that fails or takes longer than 30 s counts as an error. |
| Runner script: parameters (users, ramp-up, duration, port, think time, name), command-line mode, HTML dashboard, never overwrites a run | [`Docs/perf/run-load.ps1`](../perf/run-load.ps1) | JMeter's GUI is for editing, not for load (it eats CPU). Results are kept as evidence. |
| Levels: 100, 500, 1,000 users; ramp-up 120 s; 300 s each | run commands | Shows how the app behaves as the load grows, not just at one point. |

## 3. Watching the app under load

| Tool | Where / how | What it showed |
|---|---|---|
| **VisualVM** over JMX (`localhost:9010`) | app started with `-Dcom.sun.management.jmxremote.port=9010 ...` (README section 7) | **Monitor**: CPU low, heap fine; **Threads**: almost all request threads parked (waiting); **Sampler**: where the CPU time goes (logging, JSON, Hibernate). |
| **Thread dump** (`jcmd <pid> Thread.print`), 150 s into each run | `target/perf-results/baseline-*-threaddump.txt` | At 1,000 users: 200 request threads, **190 waiting in `HikariPool.getConnection`**, 10 running a query. The database connections were the queue. |
| **Resource sampler** | [`Docs/perf/sample-resources.ps1`](../perf/sample-resources.ps1) | CPU of the app, of MySQL and of the whole machine, heap and threads every ~6 s: MySQL at 56–64% CPU, the app under 4%. |
| **JMeter dashboard** | `Docs/perf/jmeter/baseline-*/index.html` | Response time, throughput and errors per endpoint and over time. |

## 4. What the baseline showed

| Users | Requests / s | Average | Failed | MySQL CPU |
|---:|---:|---:|---:|---:|
| 100 | 25.7 | 1.6 s | 0% | 56% |
| 500 | 28.6 | 12.0 s | 4.5% | 62% |
| 1,000 | 40.6 | 17.4 s | 21% | 64% |

At 100 users (the level that shows each endpoint's own cost best): statistics 4.1 s, summaries 2.5 s, post list
2.2 s, search 2.2 s, feed 1.6 s, comment pages 1.1–1.6 s, popular 0.7 s, one post 4 ms (already cached).

The throughput hardly grows with the users: the app is **saturated** at ~26–41 requests per second, so more users only
make the queue longer. That is a bottleneck, and phase 2 names it.
