# Phase 7 – Faster retrieval and sorting (story 4.1)

> *Faster data retrieval and sorting for high-traffic endpoints (feeds, trending posts).*

**In short:** the hot list reads come from short-lived caches that only one request at a time can fill; trending posts
are picked with a min-heap instead of a full sort; moderation picks its algorithm by the size of the word list; counts
were merged into fewer queries. Fixes bottlenecks **B1**, **B3** and **B4**.

Commits: `perf(cache): cache hot list reads and prevent cache stampedes`,
`feat(activity): lock-free view counter and top-k trending posts`,
`perf(moderation): whole-word matching, algorithm picked by list size`.

---

## 1. Caches for the hot reads, without stampedes

**Where:** [`config/CacheConfig.java`](../../src/main/java/com/blogPlatform/III/blog/config/CacheConfig.java),
[`service/PostService.java`](../../src/main/java/com/blogPlatform/III/blog/service/PostService.java),
[`service/CommentService.java`](../../src/main/java/com/blogPlatform/III/blog/service/CommentService.java),
[`service/UserService.java`](../../src/main/java/com/blogPlatform/III/blog/service/UserService.java),
[`service/TagService.java`](../../src/main/java/com/blogPlatform/III/blog/service/TagService.java)

### New caches (Caffeine, in memory)

| Cache | Method | Max entries | Lives | Why this lifetime |
|---|---|---:|---|---|
| `postList` | `PostService.search(filter, pageable)` | 1,000 | 30 s | the most requested list; a new post is also cleared at once (below) |
| `postSummaries` | `PostService.getSummaries(pageable)` | 200 | 30 s | includes comment counts, which change often |
| `postSearch` | `PostService.searchByKeyword(keyword, pageable)`, key `keyword.toLowerCase() + '|' + pageable` | 1,000 | 60 s | MySQL full-text search ignores case, so "Docker" and "docker" share one entry |
| `postComments` | `CommentService.getByPost(postId, pageable)` | 2,000 | 60 s | busy posts have ~2,000 comments; page 50 was a deep, slow query |
| `stats` | `StatsService.getDashboardStats()` | 1 | 30 s | see [phase 3](phase-3-async-request-handling.md) |

### `sync = true` on every hot cache (bottleneck B3)

```java
@Cacheable(cacheNames = CacheConfig.POST_LIST, sync = true)
public PageResponse<PostResponse> search(PostFilter filter, Pageable pageable) { ... }
```

**What:** when an entry is missing (first call or expired), **one** caller computes it; the other callers for the
same key wait for that result. Added to the new caches **and** to the existing `posts`, `popularPosts` and
`topRatedPosts`.

**Why:** in the baseline, when the 60 s popular-posts entry expired under load, every waiting request ran the same
heavy query at once (a **cache stampede**): MySQL got N copies of the slowest query exactly when it was busiest.

### Never stale after a write

| Write | Empties |
|---|---|
| `PostService.create`, `update`, `publish` | `postList`, `postSummaries`, `postSearch` (plus the Phase III evictions) |
| `PostService.delete` | the same + `postComments` |
| `CommentService.add`, `delete` | `postComments`, `postSummaries` (comment counts), `popularPosts` |
| `CommentService.update` | `postComments` |
| `UserService.update` (username shown in posts and comments) | `posts`, `postList`, `postSummaries`, `postSearch`, `postComments` |
| `TagService.delete` (tag names shown in posts) | `posts`, `postList`, `postSearch` |

**Why `allEntries = true`:** a new post can appear on any page of any filter, so the whole list cache is emptied; the
lifetimes are short, so refilling costs little.

## 2. Counts in one query (bottleneck B1)

| Code | Where | Replaces |
|---|---|---|
| `countGroupedByStatus()`: `SELECT p.status, COUNT(p) FROM Post p GROUP BY p.status` | `PostRepository` | 3 queries: all posts, published, drafts |
| `findTotals()`: `SELECT COUNT(r), AVG(r.rating) FROM Review r` | `ReviewRepository` | 2 queries: review count, average rating |

Fewer queries = fewer connections taken and less work for MySQL.

## 3. Trending posts: top k with a min-heap

**Where:** [`activity/TopK.java`](../../src/main/java/com/blogPlatform/III/blog/activity/TopK.java),
[`activity/TrendingService.java`](../../src/main/java/com/blogPlatform/III/blog/activity/TrendingService.java),
`GET /api/posts/trending?limit=1..50` in [`controller/PostController.java`](../../src/main/java/com/blogPlatform/III/blog/controller/PostController.java)

| Code | What it does | Why |
|---|---|---|
| `TrendingService`: in-memory activity index per post | counts views, comments and reviews as they happen | no SQL aggregation over 400k comments on every call |
| score = `(views + 5 × comments + 3 × reviews) / (hours since last activity + 2) ^ 1.5` | a comment weighs more than a view; old activity fades | "trending" means active **now**, not popular forever |
| `TopK.largest(items, k, order)`: a `PriorityQueue` of size k (min-heap) | keeps the best k seen so far; the weakest of them is on top, so each new item is compared with **one** element and replaces it if better | **O(n log k)** and k items of memory, instead of **O(n log n)** and a copy of all n items for a full sort. For n = 100,000, k = 10: log k ≈ 3, log n ≈ 17 |
| `TopK.largestBySorting` | the simple way (sort all, take k) | kept only for the before/after benchmark |
| `top(limit)` asks for `limit * 2`, then drops posts deleted since | – | a deleted post must not appear, and there are still `limit` results |

## 4. Moderation: whole words, algorithm picked by list size

**Where:** [`service/ContentModerator.java`](../../src/main/java/com/blogPlatform/III/blog/service/ContentModerator.java);
comments are now checked too (`CommentService.add` / `update` → `checkComment`; 400 for a banned word)

**Before (Phase IV):** `text.contains(word)` for every banned word: O(text length × number of words), and it also
matched **inside** other words ("scampi" was refused because of "scam").

| Code | What it does | Why |
|---|---|---|
| `WordList` record: `Set<String>` + shortest and longest length | the banned words in a `HashSet` | O(1) lookup; the lengths let the walk skip words that can't match |
| `findBannedWord(text, list)`: `size < SCAN_LIMIT (100) ? scanWholeWords : walkWords` | picks the algorithm | measured: below ~100 words the scan is faster, above it the walk |
| `scanWholeWords`: `indexOf` per banned word + word-boundary check (a plural "s" allowed) | for a short list | the JIT turns `indexOf` into vectorized code: for 3 words this beats any per-word loop |
| `walkWords`: one pass over the text's words, one `HashSet` lookup each | for a long list | O(text length) whatever the number of banned words |
| `findBannedWordByScanning` | the Phase IV algorithm | kept only for the benchmark |

A first version used the `HashSet` walk always: it was **30× slower** with the real 3-word list (the benchmark showed
it), so the adaptive choice was added.

## Result

At 100 users the list endpoints went from 0.4–2.5 s to **2–25 ms** (post list 2.2 s → 4 ms, summaries 2.5 s → 2 ms,
search 2.2 s → 3 ms, comment pages 1.1–1.6 s → 2 ms, popular 677 → 25 ms); MySQL CPU from 56–64% to **0.3–2.7%**. Algorithm
numbers in [phase 8](phase-8-algorithm-gains.md).

## Tests

[`CacheTest`](../../src/test/java/com/blogPlatform/III/blog/CacheTest.java): a cached page runs no SQL (Hibernate
statistics count 0 statements) and a new post or comment empties it; size and lifetime of every cache.
[`AlgorithmTest`](../../src/test/java/com/blogPlatform/III/blog/AlgorithmTest.java): top-k equals a full sort on random data
(and handles fewer items than k, and k = 0); banned words found as whole words in any case and in the plural
("scams"); "scampi" no longer refused; comments get their own message.
