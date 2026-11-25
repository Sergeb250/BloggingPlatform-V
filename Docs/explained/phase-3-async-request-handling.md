# Phase 3 – Async request handling (story 2.1)

> *Async request handling so the API answers faster and scales under concurrent use.*

**In short:** independent work runs at the same time on dedicated thread pools, the statistics endpoint releases
its request thread while it waits, and notifications are sent after the commit on another thread, so no request waits
for them. Fixes bottleneck **B2**.

Commits: `feat(async): run statistics queries in parallel on bounded pools`,
`feat(notification): notify post authors asynchronously after commit`.

---

## 1. Three bounded thread pools

**Where:** [`config/AsyncConfig.java`](../../src/main/java/com/blogPlatform/III/blog/config/AsyncConfig.java),
[`config/AsyncProperties.java`](../../src/main/java/com/blogPlatform/III/blog/config/AsyncProperties.java),
`app.async.*` in [`application.properties`](../../src/main/resources/application.properties)

| Code | What it does | Why |
|---|---|---|
| `@EnableAsync` on `AsyncConfig` | turns on `@Async` methods | needed for the notifications |
| bean `analyticsExecutor` (threads `analytics-*`, 5 / 5, queue 100) | runs the parallel statistics queries | 5 queries in parallel → 5 threads; small, because each thread takes a database connection |
| bean `notificationExecutor` (threads `notify-*`, 8 / 16, queue 1,000) | runs `@Async` notification deliveries | deliveries are slow waiting (I/O); sizes measured in phase 6 |
| bean `webAsyncExecutor` (threads `web-async-*`, 8 / 16, queue 200) | runs async controllers (`configureAsyncSupport`, 30 s timeout) | the Tomcat thread is free while the work runs |
| `pool(...)`: `CallerRunsPolicy` | when a queue is full, the calling thread runs the task itself | **back-pressure**: the caller slows down, no task is thrown away (the default policy would throw) |
| `setWaitForTasksToCompleteOnShutdown(true)`, 10 s | on shutdown, queued tasks finish first | no notification lost when the app stops |
| `getAsyncUncaughtExceptionHandler()` | logs a failed `void @Async` method | such a method has no caller to report its error to |
| `AsyncProperties` record (`Pool(coreSize, maxSize, queueCapacity)`) | binds `app.async.analytics.*`, `.notifications.*`, `.web.*` | sizes change in configuration, not in code |

**Why separate pools:** one kind of work can never take the threads of another. A burst of notifications can't
delay the statistics, and none of them uses Tomcat's request threads.

## 2. Statistics: 5 queries in parallel, async controller, cached

**Where:** [`service/StatsService.java`](../../src/main/java/com/blogPlatform/III/blog/service/StatsService.java),
[`controller/StatsController.java`](../../src/main/java/com/blogPlatform/III/blog/controller/StatsController.java),
[`repository/PostRepository.java`](../../src/main/java/com/blogPlatform/III/blog/repository/PostRepository.java),
[`repository/ReviewRepository.java`](../../src/main/java/com/blogPlatform/III/blog/repository/ReviewRepository.java)

**Before (Phase IV):** `getStats()` ran **8** count queries one after another inside one `REPEATABLE_READ`
transaction: the time was the **sum** of all queries, and one connection was held the whole time.

| Code | What it does | Why |
|---|---|---|
| `StatsService.getStats()` | starts 5 queries with `CompletableFuture.supplyAsync(query, analyticsExecutor)`: users, posts by status, comments, review totals, tags | independent queries at the same time: the answer takes as long as the **slowest** query, not the sum |
| `PostRepository.countGroupedByStatus()` (`GROUP BY p.status`) + `StatusCount` | all post statuses in **one** query | replaces 3 queries (all posts, published, drafts) |
| `ReviewRepository.findTotals()` + `ReviewTotals` | count **and** average of the reviews in one query | replaces 2 queries |
| `awaitAll(...)`: `allOf(...).get(timeout)` | waits for all 5, at most `app.stats.timeout` (10 s); on timeout cancels them; a failed query fails the answer | a slow database can't hold a thread forever |
| `getDashboardStats()` with `@Cacheable(cacheNames = STATS, key = "'dashboard'", sync = true)` | the endpoint's numbers are computed at most once per 30 s | a dashboard doesn't need numbers fresher than 30 s; `sync = true` lets only **one** request compute an expired entry (no stampede) |
| `StatsController.getStats()` returns `CompletableFuture<ResponseEntity<...>>` | Spring MVC frees the Tomcat thread at once and writes the answer when the future completes on `web-async-*` | under load the request threads stay available for other requests |
| `SecurityConfig`: `.dispatcherTypeMatchers(DispatcherType.ASYNC).permitAll()` | lets the second (async) dispatch through | the request was already authenticated on the first dispatch; the JWT filter doesn't run again |

**Trade-off (written in the code):** the 5 numbers are no longer one snapshot of the database (each query sees its own
moment). For a dashboard that is fine.

## 3. Notifications after the commit, on another thread

**Where:** [`notification/`](../../src/main/java/com/blogPlatform/III/blog/notification),
[`controller/NotificationController.java`](../../src/main/java/com/blogPlatform/III/blog/controller/NotificationController.java),
[`service/CommentService.java`](../../src/main/java/com/blogPlatform/III/blog/service/CommentService.java) (`add`),
[`service/ReviewService.java`](../../src/main/java/com/blogPlatform/III/blog/service/ReviewService.java) (`add`)

| Code | What it does | Why |
|---|---|---|
| `CommentAddedEvent`, `ReviewAddedEvent` (records) | everything a listener needs: post, title, author, the new comment / review, who wrote it | listeners never read the database again |
| `CommentService.add` / `ReviewService.add`: `events.publishEvent(...)` after `save` | announces the new comment / review inside the transaction | the service doesn't know who listens (notifications, trending) |
| `NotificationService.onCommentAdded` / `onReviewAdded`: `@Async(NOTIFICATIONS)` + `@TransactionalEventListener(phase = AFTER_COMMIT)` | runs **after the commit**, on a `notify-*` thread | AFTER_COMMIT: a rolled-back comment sends nothing. `@Async`: the request answers at once and never waits for the delivery |
| `if (postAuthorId.equals(commenterId)) return;` | no notification for your own comment / review | nobody needs to be told about their own action |
| `simulateDelivery()`: sleeps `app.notifications.delivery-delay` (200 ms; 0 ms in tests) | stands in for a slow e-mail or push service | makes the benefit of async visible and measurable |
| `NotificationChannel` interface; `NotificationInbox` (in-app) and `LogNotificationChannel` (one `NOTIFY ...` log line) | where a notification is delivered | new channels (e-mail, push) can be added without touching the service |
| `NotificationController`: `GET /api/notifications`, `DELETE /api/notifications` | the logged-in user's last 50 notifications; clear them | lets a user (and the tests) see the result |

The thread safety of the inbox and of the channel list is explained in [phase 5](phase-5-thread-safe-data-structures.md).

## Tests

| Test | Checks |
|---|---|
| [`StatsTest`](../../src/test/java/com/blogPlatform/III/blog/StatsTest.java) | exact counts with committed data; the queries run on `analytics-*` threads; the 30 s cache; the async endpoint |
| [`ApiTest.stats_isAsynchronous_andReturnsEveryCount`](../../src/test/java/com/blogPlatform/III/blog/ApiTest.java) | `/api/stats` starts async (`request().asyncStarted()`), the async dispatch returns every number |
| [`NotificationTest`](../../src/test/java/com/blogPlatform/III/blog/NotificationTest.java) | delivered on a `notify-*` thread after the commit; nothing for a rolled-back or own comment; the request doesn't wait for a slow delivery |

## Result

Statistics: 8 sequential queries **634 ms** → 5 parallel queries **289 ms** (2.2×, `StatsBenchmarkTest` on the seeded
database). Under load (with the cache): 4.1 s → **5 ms** at 100 users. Adding a comment no longer waits for the
notification.

## Try it

```powershell
curl.exe -H "Authorization: Bearer <token>" http://localhost:8080/api/stats
curl.exe -H "Authorization: Bearer <token>" http://localhost:8080/api/notifications
```
