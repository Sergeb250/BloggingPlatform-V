# Phase 10 – Final evidence and report (story 5.2)

> *Tangible evidence that the improvements are real.*

**In short:** the baseline load tests were run again, unchanged, on the Phase V code, and a final report puts
before and after side by side with tables, charts and VisualVM screenshots. A Postman collection and the test suite
let anyone check it again.

Commit: `docs(perf): add load-test plans, HTML reports and Phase V docs`.

---

## 1. The final report

**Where:** [`Docs/perf/final-report.html`](../perf/final-report.html) (one self-contained page: open it in a browser)

| Section | Shows |
|---|---|
| 1. Methodology | what was kept the same (machine, data, JMeter plan, JDK, port; only the jar changes), what was measured and how |
| 2. Before vs after by load level | requests / s, average, p90, p99, failures, at 100 / 500 / 1,000 users |
| 3. Response time per endpoint | the 11 requests of the plan, before vs after (bars) |
| 4. Thread usage | from the thread dumps: 190 of 200 request threads waiting for a connection before, none after |
| 5. CPU and memory | CPU of the app, MySQL and the machine; heap; threads (charts over time) |
| 6. Thread pool tuning | the saturation runs and the notification pool runs ([phase 6](phase-6-thread-pool-tuning.md)) |
| 7. Algorithms | the benchmark tables and charts ([phase 8](phase-8-algorithm-gains.md)) |
| 8. Concurrency and data integrity | 2,000 comments sent, 2,000 saved, 0 lost; the concurrent tests ([phase 4](phase-4-concurrent-api-tests.md), [5](phase-5-thread-safe-data-structures.md)) |
| 9. Bottleneck by bottleneck | B1–B4: what was found, what was changed, the number before and after |
| 10. VisualVM after | Monitor, Threads and Sampler screenshots of the optimized app (the baseline ones are in the baseline report) |
| 11. Postman | how to run the collection |
| 12. Limits | what the measurement can and can't say |

JMeter's own dashboards for every run are linked from the report:
before [`100`](../perf/jmeter/baseline-100/index.html) · [`500`](../perf/jmeter/baseline-500/index.html) · [`1,000`](../perf/jmeter/baseline-1000/index.html),
after [`100`](../perf/jmeter/after-100/index.html) · [`500`](../perf/jmeter/after-500/index.html) · [`1,000`](../perf/jmeter/after-1000/index.html).

## 2. The headline numbers

| Users | Requests / s | Average | p90 | Failed | MySQL CPU |
|---:|---|---|---|---|---|
| 100 | 25.7 → **53.1** | 1.6 s → **6 ms** | 5.2 s → **6 ms** | 0% → 0% | 56% → **0.3%** |
| 500 | 28.6 → **266.4** | 12.0 s → **4 ms** | 24.5 s → **4 ms** | 4.5% → **0%** | 62% → **1.3%** |
| 1,000 | 40.6 → **530.6** | 17.4 s → **5 ms** | 30 s → **10 ms** | 21% → **0%** | 64% → **2.7%** |

Without pauses (saturation), the optimized app serves about **2,400–2,600 requests per second** (baseline: ~40).

## 3. How the report is built

The reports are generated from the measured files, not typed by hand: a small Node script reads the JMeter results
(`.jtl`), the sampler CSV files, the thread dumps and the benchmark CSV files, computes the tables and draws the
charts as inline SVG, and embeds the VisualVM screenshots as images inside the page. So the HTML file needs nothing
else to open, and every number in it comes from a run.

## 4. Check it yourself

| What | Where | How |
|---|---|---|
| Postman collection: the hot endpoints twice each (the second call comes from the cache) with time limits, and the Phase V features (a view counted, the view count, trending, health, a comment that answers at once and the author's notification that arrives asynchronously) | [`postman/blog-platform-V-performance.postman_collection.json`](../../postman/blog-platform-V-performance.postman_collection.json) | import into Postman, run with the Collection Runner against the app (`baseUrl` = `http://localhost:8080`) |
| Postman collection of the baseline requests | [`postman/blog-platform-V-baseline.postman_collection.json`](../../postman/blog-platform-V-baseline.postman_collection.json) | the same requests JMeter sends, to try them one by one |
| The test suite | `./mvnw test` | 250 tests, 2 opt-in benchmarks skipped; each of the 7 Phase V commits passes on its own |
| A load test | [`Docs/perf/run-load.ps1`](../perf/run-load.ps1) | `.\Docs\perf\run-load.ps1 -Users 1000 -RampUp 120 -Duration 300 -Port 8080 -Name my-run`, then open `target\perf-results\my-run-report\index.html` |

## 5. Limits (stated in the report)

- JMeter, the app and MySQL share one 4-core laptop, so the absolute numbers are lower than on separate servers; the
  before / after comparison is fair because both ran the same way.
- One run per level; the repeated runs that were made differed by up to ~8%, far less than the gains measured.
- With the users' 1–2 s pauses, the "after" throughput is limited by the users, not by the server: the saturation runs
  of phase 6 show the server's real capacity.
