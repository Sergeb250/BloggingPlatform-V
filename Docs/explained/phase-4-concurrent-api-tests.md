# Phase 4 – Concurrent API tests (story 2.2)

> *Test concurrent API calls for stability and responsiveness under load.*

**In short:** many users at once, for reads **and** writes: the API must stay fast, return no errors and lose no
data. Tested two ways: JMeter against the running app, and JUnit tests that start many threads at the same moment
against the real database.

---

## 1. Many simultaneous reads (JMeter)

| What | Where | Why |
|---|---|---|
| The **same** read plan as the baseline, at 100 / 500 / 1,000 users, on the Phase V jar | [`Docs/perf/blog-load.jmx`](../perf/blog-load.jmx), [`run-load.ps1`](../perf/run-load.ps1) | only the code changes, so the numbers can be compared with the baseline |
| Dashboards of the runs | [`after-100`](../perf/jmeter/after-100/index.html), [`after-500`](../perf/jmeter/after-500/index.html), [`after-1000`](../perf/jmeter/after-1000/index.html) | the evidence |

Result at 1,000 users: average **17.4 s → 5 ms**, failures **21% → 0%**, 40.6 → 530.6 requests per second.

## 2. Many simultaneous writes (JMeter)

| What | Where | Why |
|---|---|---|
| Plan: each of N users logs in, then adds M comments to the **same** post as fast as possible | [`Docs/perf/blog-writes.jmx`](../perf/blog-writes.jmx) | the worst case for writes: everyone on one row's children at once |
| Script: counts the post's comments **before** and **after** (`GET /api/posts/{id}/comments/count`), compares with the number of successful requests | [`Docs/perf/run-writes.ps1`](../perf/run-writes.ps1) | "no error" is not enough: every accepted comment must really be stored |

Result: 200 users × 10 comments → **2,000 sent, 2,000 saved, 0 lost**, in all three notification-pool settings of
phase 6, and every expected notification was delivered.

## 3. Concurrent JUnit tests on the real database

**Where:** [`ConcurrentWritesTest.java`](../../src/test/java/com/blogPlatform/III/blog/ConcurrentWritesTest.java),
helper [`Concurrently.java`](../../src/test/java/com/blogPlatform/III/blog/Concurrently.java)

| Code | What it does | Why |
|---|---|---|
| `Concurrently.run(threads, task)` | starts N threads that wait on a `CountDownLatch` **start gate**, opens the gate, waits for all (60 s max), rethrows the first failure | without a gate the threads start one after another and rarely overlap; with it they really hit the code at the same moment |
| `manyUsersComment_atTheSameTime_noCommentAndNoNotificationIsLost` | 20 threads × 10 comments on one post | exactly **200** comments in the database **and 200** notifications delivered (a counting channel registered with `NotificationService.register`) |
| `tenEditorsSaveTheSameVersion_exactlyOneWins_theOthersGetAConflict` | 10 threads edit the same post with the same `version` | exactly **1** saved and **9** get a conflict (optimistic locking); the version goes up by one. No silent overwrite. |
| `oneUserReviewsTenTimesAtOnce_onlyOneReviewIsStored` | one user sends 10 reviews of one post at once | **1** stored, **9** refused, by the service check or by the database's unique key when several pass the check together |

These tests are **not** rolled back (unlike most tests): the threads use their own transactions, so the data is
committed and cleaned up in `@AfterEach`.

## Why both JMeter and JUnit

JMeter shows the whole system under load (Tomcat, security, JSON, database) and gives timings. The JUnit tests are
exact and repeatable: they check counts to the unit and run on every `mvnw test`, so a change that breaks thread
safety fails the build.
