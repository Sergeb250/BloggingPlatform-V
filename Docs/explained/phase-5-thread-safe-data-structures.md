# Phase 5 – Thread-safe data structures (story 3.1)

> *Thread-safe data structures for reliable concurrent operations on posts and comments.*

**In short:** the shared in-memory state of Phase V (post view counts, notification inboxes, notification channels,
the trending index) is read and written by many threads at once. Each structure was chosen for its access pattern so
that no update is lost and nobody blocks more than needed.

Commits: `feat(notification): ...`, `feat(activity): lock-free view counter and top-k trending posts`.

---

## 1. Post views: `ConcurrentHashMap` + `LongAdder`, written in batches

**Where:** [`activity/PostViewCounter.java`](../../src/main/java/com/blogPlatform/III/blog/activity/PostViewCounter.java),
called by `PostController.getById`; column `view_count` in [`entity/Post.java`](../../src/main/java/com/blogPlatform/III/blog/entity/Post.java)

| Code | What it does | Why |
|---|---|---|
| `Map<Long, LongAdder> pending = new ConcurrentHashMap<>()` | one counter per post | `computeIfAbsent` creates exactly one counter per post, even when two threads see a new post at the same moment (a `HashMap` could lose one, or break) |
| `record(postId)`: `computeIfAbsent(...).increment()` | counts a view in memory | reading a post no longer writes to the database |
| `LongAdder` (not `long++`, not `AtomicLong`) | increments from many threads go to separate cells | `long++` loses updates (read-add-write is not atomic); `AtomicLong` is correct but all threads fight over one value; `LongAdder` is made for "many writers, few readers" |
| `@Scheduled(fixedDelayString = "${app.views.flush-interval:5s}") flush()` | every 5 s: `sumThenReset()` per post, then **one** JDBC batch `UPDATE posts SET view_count = view_count + ? WHERE post_id = ?` | write-behind: 1,000 views of a post become one `UPDATE ... + 1000`. `sumThenReset` takes each cell with an atomic get-and-set, so a view counted during the flush is in this batch or the next, never lost |
| `catch (DataAccessException e)`: adds the counts back | if the database is down, the views are retried at the next flush | no view lost on a failure |
| entries are never removed from the map | – | removing a counter could drop an increment made between reading and removing it |
| `@PreDestroy flushOnShutdown()` | writes the last counts when the app stops | nothing lost on a normal shutdown |
| `Post.viewCount`: `@Column(insertable = false, updatable = false)`, `@ColumnDefault("0")` | JPA never writes the column | otherwise saving an edited post would write back the count it loaded and erase the views flushed in the meantime (a lost update) |
| `PostService.getViews` + `GET /api/posts/{id}/views` | stored count + `pending(id)` | the user sees the exact number, flushed or not |

## 2. Notification inbox: `ConcurrentHashMap` + `synchronized` per user

**Where:** [`notification/NotificationInbox.java`](../../src/main/java/com/blogPlatform/III/blog/notification/NotificationInbox.java)

| Code | What it does | Why |
|---|---|---|
| `Map<Long, Deque<Notification>> inboxes = new ConcurrentHashMap<>()` | one inbox per user | `computeIfAbsent` again: one inbox per user, safely |
| `synchronized (inbox) { addFirst; while (size > 50) removeLast; }` | adds the newest and trims to `MAX_PER_USER` (50) as **one** step | two separate steps could interleave: two threads add, both see 51, the inbox grows past 50; and `ArrayDeque` itself is not thread-safe |
| `read()`: `synchronized (inbox) { List.copyOf(inbox) }` | returns a copy | the caller never sees a half-changed deque and can't change it |
| the lock is **per user** | – | deliveries to different users never wait for each other |

## 3. Notification channels: `CopyOnWriteArrayList`

**Where:** [`notification/NotificationService.java`](../../src/main/java/com/blogPlatform/III/blog/notification/NotificationService.java)

| Code | What it does | Why |
|---|---|---|
| `channels = new CopyOnWriteArrayList<>(channels)` | the list of delivery channels | read on **every** delivery by many `notify-*` threads, changed almost never (`register`). Copy-on-write: readers never lock and never see a half-changed list; a write copies the array, which is cheap because it is rare |
| `AtomicLong ids` | notification ids | unique ids from many threads without a lock |

## 4. Trending index: `ConcurrentHashMap` of `LongAdder`s

**Where:** [`activity/TrendingService.java`](../../src/main/java/com/blogPlatform/III/blog/activity/TrendingService.java)

| Code | What it does | Why |
|---|---|---|
| `Map<Long, Activity> index = new ConcurrentHashMap<>()` | views, comments and reviews per post | many request threads (views) and listeners (comments, reviews) write at once |
| `Activity`: three `LongAdder`s + `volatile long lastActivityMillis` | the counters of one post | `LongAdder` for the same reason as the view counter; `volatile` so every thread sees the latest time without a lock |
| `onCommentAdded` / `onReviewAdded` with `@TransactionalEventListener(AFTER_COMMIT)` | counts only committed comments and reviews | a rolled-back comment doesn't make a post trend |

## Tests

**Where:** [`ThreadSafetyTest.java`](../../src/test/java/com/blogPlatform/III/blog/ThreadSafetyTest.java), with
`ExecutorService` + `CountDownLatch` start gate (`Concurrently`); each test is `@RepeatedTest(5)`, because a race
that shows up only sometimes would fail one of the repetitions.

| Test | Checks |
|---|---|
| `viewCounter_losesNoView_whileTheFlushRunsAtTheSameTime` | 32 threads × 5,000 views on 4 posts while another thread flushes as fast as it can: after the last flush, exactly 160,000 views were written and none is left pending |
| `inbox_keepsExactlyTheNewest50_whenManyThreadsDeliverAndReadAtOnce` | 32 threads × 1,000 deliveries to one user, reading in between: never more than 50 at any read, exactly 50 distinct notifications at the end |
| `trending_countsEveryView_fromManyThreads` | exact counts, and the busiest post leads |

Plus `ConcurrentWritesTest` ([phase 4](phase-4-concurrent-api-tests.md)) for the database side.
