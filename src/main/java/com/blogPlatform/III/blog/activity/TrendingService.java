package com.blogPlatform.III.blog.activity;

import com.blogPlatform.III.blog.dto.response.TrendingPostResponse;
import com.blogPlatform.III.blog.entity.Post;
import com.blogPlatform.III.blog.notification.CommentAddedEvent;
import com.blogPlatform.III.blog.notification.ReviewAddedEvent;
import com.blogPlatform.III.blog.repository.PostRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Function;
import java.util.stream.Collectors;

// Trending posts from an in-memory activity index (no SQL aggregation over the 400k comments):
// views, comments and reviews are counted per post as they happen, and recent activity weighs more.
// score = (views + 5 x comments + 3 x reviews) / (hours since the last activity + 2) ^ 1.5
// The top k comes from a min-heap (TopK): O(n log k) instead of sorting every active post.
@Service
public class TrendingService {

    static final double COMMENT_WEIGHT = 5;
    static final double REVIEW_WEIGHT = 3;

    private final Map<Long, Activity> index = new ConcurrentHashMap<>();
    private final PostRepository postRepository;
    private final Clock clock;

    public TrendingService(PostRepository postRepository, Clock clock) {
        this.postRepository = postRepository;
        this.clock = clock;
    }

    public void recordView(Long postId) {
        activity(postId).views.increment();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCommentAdded(CommentAddedEvent event) {
        activity(event.postId()).comments.increment();
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onReviewAdded(ReviewAddedEvent event) {
        activity(event.postId()).reviews.increment();
    }

    public List<TrendingPostResponse> top(int limit) {
        long now = clock.millis();
        List<Scored> scored = new ArrayList<>(index.size());
        index.forEach((postId, activity) -> scored.add(new Scored(postId, activity, activity.score(now))));

        // a few extra: posts deleted since their activity are dropped below
        List<Scored> best = TopK.largest(scored, limit * 2, Comparator.comparingDouble(Scored::score));
        Map<Long, Post> livePosts = postRepository.findAllById(best.stream().map(Scored::postId).toList()).stream()
                .collect(Collectors.toMap(Post::getId, Function.identity()));

        return best.stream()
                .filter(s -> livePosts.containsKey(s.postId()))
                .limit(limit)
                .map(s -> new TrendingPostResponse(s.postId(), livePosts.get(s.postId()).getTitle(),
                        Math.round(s.score() * 100) / 100.0, s.activity().views.sum(),
                        s.activity().comments.sum(), s.activity().reviews.sum()))
                .toList();
    }

    private Activity activity(Long postId) {
        Activity activity = index.computeIfAbsent(postId, id -> new Activity());
        activity.lastActivityMillis = clock.millis();
        return activity;
    }

    static final class Activity {
        final LongAdder views = new LongAdder();
        final LongAdder comments = new LongAdder();
        final LongAdder reviews = new LongAdder();
        volatile long lastActivityMillis;

        double score(long nowMillis) {
            double weight = views.sum() + COMMENT_WEIGHT * comments.sum() + REVIEW_WEIGHT * reviews.sum();
            double hours = Math.max(0, nowMillis - lastActivityMillis) / 3_600_000.0;
            return weight / Math.pow(hours + 2, 1.5);
        }
    }

    record Scored(Long postId, Activity activity, double score) {
    }
}
