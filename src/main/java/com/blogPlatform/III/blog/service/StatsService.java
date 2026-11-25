package com.blogPlatform.III.blog.service;

import com.blogPlatform.III.blog.config.AsyncConfig;
import com.blogPlatform.III.blog.config.CacheConfig;
import com.blogPlatform.III.blog.dto.response.StatsResponse;
import com.blogPlatform.III.blog.entity.PostStatus;
import com.blogPlatform.III.blog.repository.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Supplier;

// Phase IV ran 8 count queries one after another in one REPEATABLE_READ transaction, holding one database
// connection for the whole time (bottleneck B2 of the baseline report). Now 5 independent queries run at the
// same time on the analytics pool, each on its own connection: the answer takes as long as the slowest query,
// not the sum of all. Trade-off: the numbers are no longer one snapshot of the database (each query sees the
// data of its own moment), which is fine for a dashboard.
@Service
public class StatsService {

    private final UserRepository userRepository;
    private final PostRepository postRepository;
    private final CommentRepository commentRepository;
    private final ReviewRepository reviewRepository;
    private final TagRepository tagRepository;
    private final Executor analyticsExecutor;
    private final Duration timeout;

    public StatsService(UserRepository userRepository, PostRepository postRepository,
                        CommentRepository commentRepository, ReviewRepository reviewRepository,
                        TagRepository tagRepository,
                        @Qualifier(AsyncConfig.ANALYTICS) Executor analyticsExecutor,
                        @Value("${app.stats.timeout:10s}") Duration timeout) {
        this.userRepository = userRepository;
        this.postRepository = postRepository;
        this.commentRepository = commentRepository;
        this.reviewRepository = reviewRepository;
        this.tagRepository = tagRepository;
        this.analyticsExecutor = analyticsExecutor;
        this.timeout = timeout;
    }

    // The dashboard endpoint: computed at most once per cache period (app cache "stats", 30 s). sync = true:
    // when the entry expires under load, one caller computes it and the others wait for that result instead of
    // all running the same queries at once (no cache stampede).
    @Cacheable(cacheNames = CacheConfig.STATS, key = "'dashboard'", sync = true)
    public StatsResponse getDashboardStats() {
        return getStats();
    }

    // always fresh numbers
    public StatsResponse getStats() {
        CompletableFuture<Long> users = query(userRepository::count);
        CompletableFuture<Map<PostStatus, Long>> posts = query(this::countPostsByStatus);
        CompletableFuture<Long> comments = query(commentRepository::count);
        CompletableFuture<ReviewRepository.ReviewTotals> reviews = query(reviewRepository::findTotals);
        CompletableFuture<Long> tags = query(tagRepository::count);

        awaitAll(users, posts, comments, reviews, tags);

        Map<PostStatus, Long> byStatus = posts.join();
        long published = byStatus.getOrDefault(PostStatus.PUBLISHED, 0L);
        long drafts = byStatus.getOrDefault(PostStatus.DRAFT, 0L);
        long allPosts = byStatus.values().stream().mapToLong(Long::longValue).sum();
        Double average = reviews.join().getAverage();

        return new StatsResponse(
                users.join(),
                allPosts,
                published,
                drafts,
                comments.join(),
                reviews.join().getTotal(),
                tags.join(),
                average == null ? 0.0 : Math.round(average * 100) / 100.0);
    }

    private Map<PostStatus, Long> countPostsByStatus() {
        Map<PostStatus, Long> counts = new EnumMap<>(PostStatus.class);
        for (PostRepository.StatusCount row : postRepository.countGroupedByStatus()) {
            counts.put(row.getStatus(), row.getTotal());
        }
        return counts;
    }

    private <T> CompletableFuture<T> query(Supplier<T> query) {
        return CompletableFuture.supplyAsync(query, analyticsExecutor);
    }

    // waits for every query, but never longer than the timeout; a failed query fails the whole answer
    private void awaitAll(CompletableFuture<?>... queries) {
        try {
            CompletableFuture.allOf(queries).get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            for (CompletableFuture<?> query : queries) {
                query.cancel(true);
            }
            throw new IllegalStateException("Statistics took longer than " + timeout, e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("Statistics failed", e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while computing statistics", e);
        }
    }
}
