# Phase V explained, epic by epic

One PDF per epic of the Phase V brief. Each one explains, in plain words and with diagrams, **what** was built,
**where** it is in the code, **how** it works and **why** it was done that way. Each also includes the questions a
reviewer may ask, with answers, and a glossary.

| Epic | User stories | PDF |
|---|---|---|
| 1 · Performance Bottleneck Analysis | 1.1 find the bottlenecks · 1.2 the bottleneck report | [epic-1-performance-bottleneck-analysis.pdf](epic-1-performance-bottleneck-analysis.pdf) |
| 2 · Asynchronous Programming Implementation | 2.1 async request handling · 2.2 concurrent API tests | [epic-2-asynchronous-programming.pdf](epic-2-asynchronous-programming.pdf) |
| 3 · Concurrency and Thread Safety | 3.1 thread-safe data structures · 3.2 thread pool tuning | [epic-3-concurrency-and-thread-safety.pdf](epic-3-concurrency-and-thread-safety.pdf) |
| 4 · Data and Algorithmic Optimization | 4.1 faster retrieval and sorting · 4.2 measuring the gains | [epic-4-data-and-algorithmic-optimization.pdf](epic-4-data-and-algorithmic-optimization.pdf) |
| 5 · Metrics Collection and Reporting | 5.1 runtime metrics · 5.2 tangible evidence | [epic-5-metrics-collection-and-reporting.pdf](epic-5-metrics-collection-and-reporting.pdf) |

The measurements behind the numbers are in [`Docs/perf`](../perf): the baseline report, the final report and the
JMeter dashboards (HTML: open them from disk in a browser).
