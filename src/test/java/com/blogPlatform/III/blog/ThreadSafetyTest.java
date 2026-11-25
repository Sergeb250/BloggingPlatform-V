package com.blogPlatform.III.blog;

import com.blogPlatform.III.blog.activity.PostViewCounter;
import com.blogPlatform.III.blog.activity.TrendingService;
import com.blogPlatform.III.blog.dto.response.TrendingPostResponse;
import com.blogPlatform.III.blog.entity.Post;
import com.blogPlatform.III.blog.notification.Notification;
import com.blogPlatform.III.blog.notification.NotificationInbox;
import com.blogPlatform.III.blog.repository.PostRepository;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

// Phase V, story 3.1: the shared in-memory structures under real contention (no Spring). Each test runs 5 times:
// a race that shows up only sometimes would fail one of the repetitions.
class ThreadSafetyTest {

    static final int THREADS = 32;

    @RepeatedTest(5)
    void viewCounter_losesNoView_whileTheFlushRunsAtTheSameTime() throws Exception {
        AtomicLong written = new AtomicLong();
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.batchUpdate(anyString(), anyList())).thenAnswer(call -> {
            List<Object[]> rows = call.getArgument(1);
            rows.forEach(row -> written.addAndGet((Long) row[0]));
            return new int[rows.size()];
        });
        PostViewCounter counter = new PostViewCounter(jdbc);

        // 32 threads x 5,000 views on 4 posts, while another thread flushes as fast as it can
        AtomicBoolean done = new AtomicBoolean();
        Thread flusher = new Thread(() -> {
            while (!done.get()) {
                counter.flush();
            }
        });
        flusher.start();
        Concurrently.run(THREADS, thread -> {
            for (int i = 0; i < 5_000; i++) {
                counter.record((long) (i % 4));
            }
        });
        done.set(true);
        flusher.join();
        counter.flush();

        assertEquals(THREADS * 5_000L, written.get());
        assertEquals(0, LongStream.range(0, 4).map(counter::pending).sum());
    }

    @RepeatedTest(5)
    void inbox_keepsExactlyTheNewest50_whenManyThreadsDeliverAndReadAtOnce() throws Exception {
        NotificationInbox inbox = new NotificationInbox();
        AtomicLong ids = new AtomicLong();

        Concurrently.run(THREADS, thread -> {
            for (int i = 0; i < 1_000; i++) {
                inbox.deliver(new Notification(ids.incrementAndGet(), 7L, "COMMENT", 1L, "m", Instant.now()));
                if (i % 100 == 0) {
                    assertTrue(inbox.read(7L).size() <= NotificationInbox.MAX_PER_USER);
                }
            }
        });

        List<Notification> kept = inbox.read(7L);
        assertEquals(NotificationInbox.MAX_PER_USER, kept.size());
        assertEquals(kept.size(), kept.stream().map(Notification::id).distinct().count());
    }

    @RepeatedTest(5)
    void trending_countsEveryView_fromManyThreads() throws Exception {
        PostRepository posts = mock(PostRepository.class);
        when(posts.findAllById(anyList())).thenAnswer(call -> {
            List<Long> ids = call.getArgument(0);
            return ids.stream().map(ThreadSafetyTest::post).toList();
        });
        TrendingService trending = new TrendingService(posts, Clock.systemUTC());

        // post 1 gets 10 views per thread per round, post 2 gets 1: post 1 must lead with the exact count
        Concurrently.run(THREADS, thread -> {
            for (int i = 0; i < 1_000; i++) {
                for (int v = 0; v < 10; v++) {
                    trending.recordView(1L);
                }
                trending.recordView(2L);
            }
        });

        List<TrendingPostResponse> top = trending.top(2);
        assertEquals(List.of(1L, 2L), top.stream().map(TrendingPostResponse::postId).toList());
        assertEquals(THREADS * 10_000L, top.get(0).views());
        assertEquals(THREADS * 1_000L, top.get(1).views());
    }

    private static Post post(Long id) {
        Post post = new Post();
        post.setId(id);
        post.setTitle("Post " + id);
        return post;
    }
}
