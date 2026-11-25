# Phase 8 – Measure the algorithm gains (story 4.2)

> *Measure and show the effect of the algorithmic optimizations.*

**In short:** every algorithm changed in phases 3 and 7 has a "before" and an "after" number, measured in the same
JVM with the same data. The benchmarks are tests that are skipped by default and run on demand.

---

## 1. The benchmark tests

| Test | Where | What it measures | How to run |
|---|---|---|---|
| `AlgorithmBenchmarkTest` | [`src/test/.../AlgorithmBenchmarkTest.java`](../../src/test/java/com/blogPlatform/III/blog/AlgorithmBenchmarkTest.java) | moderation (3 … 1,000 banned words, 10 KB text), top 10 of 100,000 (sort vs heap), 200,000 comments (sequential vs parallel stream) | `./mvnw test -Dtest=AlgorithmBenchmarkTest -Dbenchmark=true` |
| `StatsBenchmarkTest` | [`src/test/.../StatsBenchmarkTest.java`](../../src/test/java/com/blogPlatform/III/blog/StatsBenchmarkTest.java) | statistics: 8 sequential queries (Phase IV) vs 5 parallel queries (Phase V) on the seeded database | `./mvnw test -Dtest=StatsBenchmarkTest -Dbenchmark=true -Dspring.datasource.url=jdbc:mysql://localhost:3306/blog_db` |

**How they measure** (`medianMillis` in `AlgorithmBenchmarkTest`): 5 warm-up runs first (so the JIT has compiled the
code), then 15 timed runs; the **median** is reported (one slow round from garbage collection doesn't distort it). Both versions run in the same JVM,
one after the other. Results go to `target/perf-results/algorithms.csv`. Each benchmark also **checks** that both
versions give the same answer, so a faster but wrong version would fail.

**Why opt-in (`-Dbenchmark=true`):** they take time and the timing depends on the machine; the normal `mvnw test`
stays fast and stable. That is why `mvnw test` reports 2 skipped tests.

## 2. Results (median)

| What | Before | After | Gain |
|---|---|---|---:|
| Statistics on the seeded database | 8 sequential queries: 634 ms | 5 parallel queries: 289 ms | **2.2×** |
| Top 10 of 100,000 scores (trending) | full sort: 29.4 ms | min-heap of 10: 0.9 ms | **32×** |
| Moderator, 1,000 banned words (×100 texts) | Phase IV scan: 196 ms | Phase V adaptive: 30 ms | **6.5×** |
| Moderator, 3 banned words (×100 texts) | Phase IV scan: 0.61 ms | Phase V adaptive: 0.57 ms | 1.1× (same, and now whole words) |
| Moderate 200,000 short comments | sequential stream: 34 ms | parallel stream: 7 ms | **4.9×** |

### Scan per word vs `HashSet` walk (10 KB text, ×100)

| Banned words | Scan per word | HashSet walk | Faster |
|---:|---:|---:|---|
| 3 | 0.58 ms | 10.0 ms | scan |
| 10 | 1.3 ms | 11.5 ms | scan |
| 30 | 4.5 ms | 10.5 ms | scan |
| 100 | 13.3 ms | 10.5 ms | walk |
| 300 | 44.3 ms | 14.6 ms | walk |
| 1,000 | 198 ms | 32 ms | walk |

This table is **why** the moderator switches at 100 words (`ContentModerator.SCAN_LIMIT`): the scan grows with the
number of words, the walk doesn't. Picking one algorithm for all sizes would have been slower somewhere.

## 3. What the numbers mean

- **Statistics:** the parallel version takes about as long as its slowest query; under load the 30 s cache matters
  even more (4.1 s → 5 ms at 100 users).
- **Top k:** the heap only keeps 10 items and compares each score with the weakest of them; sorting moves all 100,000.
- **Parallel stream:** moderation keeps no shared state, so the 200,000 comments can be split over all cores safely.
  It is measured here as the batch case; the app itself moderates one post or comment per request.

The charts are in the final report, section 7: [`Docs/perf/final-report.html`](../perf/final-report.html).
