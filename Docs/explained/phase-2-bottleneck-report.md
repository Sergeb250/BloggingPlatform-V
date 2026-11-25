# Phase 2 – Bottleneck report (story 1.2)

> *A bottleneck report so that optimization is backed by data.*

**In short:** turn the phase 1 measurements into a report that names each bottleneck, shows the evidence, explains
the cause and points to the fix. Every later phase fixes something this report found.

---

## The report

| What | Where |
|---|---|
| The report, one self-contained HTML page (charts and VisualVM screenshots inside) | [`Docs/perf/baseline-report.html`](../perf/baseline-report.html) |
| JMeter's own dashboards for the three levels | [`Docs/perf/jmeter/baseline-100`](../perf/jmeter/baseline-100/index.html), [`-500`](../perf/jmeter/baseline-500/index.html), [`-1000`](../perf/jmeter/baseline-1000/index.html) |

Contents: method; latency, throughput and failures per level and per endpoint; CPU of the app, MySQL and the machine;
heap; thread states from the thread dumps; VisualVM Monitor / Threads / Sampler screenshots of every level; the
bottlenecks; the limits of the measurement; how to reproduce it.

## The four bottlenecks

| # | Bottleneck | Evidence | Cause | Fixed in |
|---|---|---|---|---|
| **B1** | **Database connections and MySQL CPU** | 190 of 200 request threads waiting in `HikariPool.getConnection`; MySQL at 56–64% CPU while the app used under 4% | heavy queries over 100k posts / 400k comments, each holding one of only **10** connections | phase 7 (caches), phase 6 (20 connections) |
| **B2** | **Statistics** (`/api/stats`) | the slowest endpoint: 4.1 s at 100 users, 44% failures at 1,000 | 8 count queries **one after another** on the request thread, in one `REPEATABLE_READ` transaction holding one connection | phase 3 (parallel, async, cached) |
| **B3** | **Popular posts: cache stampede** | 0.7 s at 100 users although cached; several threads running the same popular-posts query in the dumps | when the 60 s entry expired, **every** waiting request recomputed it at the same time | phase 7 (`sync = true`) |
| **B4** | **Uncached list reads** | post list 2.2 s, summaries 2.5 s, search 2.2 s, comment pages 1.1–1.6 s at 100 users; the biggest queues for a connection | no cache: every call runs a page query **and** a `COUNT` for the total; summaries add a comment-count subquery per row | phase 7 (short-lived caches) |

Also found: logging used about **26%** of the app's CPU in the Sampler (fixed in phase 9 with an `AsyncAppender`).

Not bottlenecks: one post (cached, 4 ms), memory (heap far below its limit), the app's own CPU (the threads wait,
they don't compute).

## Why a report first

Optimizing without measuring guesses. The report shows that the problem was **not** the Java code's speed (CPU was
low) but **waiting**: for connections, for a database busy with repeated heavy queries, and for sequential work. So
the fixes are about doing less database work (caches), doing independent work at the same time (async), and sizing
the pools; phase 10 measures the same things again to prove it.
