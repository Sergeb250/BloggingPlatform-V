package com.blogPlatform.III.blog;

import com.blogPlatform.III.blog.dto.request.CommentRequest;
import com.blogPlatform.III.blog.dto.request.PostRequest;
import com.blogPlatform.III.blog.dto.request.ReviewRequest;
import com.blogPlatform.III.blog.dto.request.UserRequest;
import com.blogPlatform.III.blog.dto.response.PostResponse;
import com.blogPlatform.III.blog.dto.response.UserResponse;
import com.blogPlatform.III.blog.entity.PostStatus;
import com.blogPlatform.III.blog.notification.Notification;
import com.blogPlatform.III.blog.notification.NotificationChannel;
import com.blogPlatform.III.blog.notification.NotificationInbox;
import com.blogPlatform.III.blog.notification.NotificationService;
import com.blogPlatform.III.blog.repository.CommentRepository;
import com.blogPlatform.III.blog.service.CommentService;
import com.blogPlatform.III.blog.service.PostService;
import com.blogPlatform.III.blog.service.ReviewService;
import com.blogPlatform.III.blog.service.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

// Phase V, story 2.1: notification dispatch with @Async after the commit. Not @Transactional: listeners run
// only after a real commit.
@SpringBootTest
@ActiveProfiles("test")
class NotificationTest {

    // registered once for the whole (shared) Spring context, emptied before each test
    static final Recorder RECORDER = new Recorder();
    static boolean registered;

    @Autowired NotificationService notificationService;
    @Autowired NotificationInbox inbox;
    @Autowired UserService userService;
    @Autowired PostService postService;
    @Autowired CommentService commentService;
    @Autowired ReviewService reviewService;
    @Autowired CommentRepository commentRepository;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired JdbcTemplate jdbc;
    @Autowired CacheManager cacheManager;

    UserResponse author;
    UserResponse reader;
    PostResponse post;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        if (!registered) {
            notificationService.register(RECORDER);
            registered = true;
        }
        RECORDER.clear();
        author = userService.register(new UserRequest("author", "author@test.com", "secret123"));
        reader = userService.register(new UserRequest("reader", "reader@test.com", "secret123"));
        post = postService.create(author.id(), new PostRequest("Async in Spring", "Text", PostStatus.PUBLISHED, null));
        inbox.clear(author.id());
    }

    @AfterEach
    void cleanUp() {
        RECORDER.release();
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM tags");
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    @Test
    void commentOnSomeoneElsesPost_notifiesTheAuthor_onANotificationThread() throws Exception {
        commentService.add(post.id(), reader.id(), new CommentRequest("Great post"));

        Delivery delivery = RECORDER.awaitOne();
        assertEquals(author.id(), delivery.notification().recipientId());
        assertEquals("COMMENT", delivery.notification().type());
        assertEquals("reader commented on your post \"Async in Spring\"", delivery.notification().message());
        assertTrue(delivery.thread().startsWith("notify-"), "delivered on " + delivery.thread());
        assertEquals(List.of(delivery.notification()), inbox.read(author.id()));
    }

    @Test
    void review_notifiesTheAuthorWithTheRating() throws Exception {
        reviewService.add(post.id(), reader.id(), new ReviewRequest(5, "Clear"));

        assertEquals("reader rated your post \"Async in Spring\" 5/5", RECORDER.awaitOne().notification().message());
    }

    @Test
    void ownComment_sendsNothing() throws Exception {
        commentService.add(post.id(), author.id(), new CommentRequest("Thanks for reading"));

        Thread.sleep(300);
        assertTrue(RECORDER.deliveries.isEmpty());
    }

    @Test
    void rolledBackComment_sendsNothing() throws Exception {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            try {
                commentService.add(post.id(), reader.id(), new CommentRequest("Never saved"));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            status.setRollbackOnly();
        });

        Thread.sleep(300);
        assertTrue(RECORDER.deliveries.isEmpty());
        assertEquals(0, commentRepository.countByPostId(post.id()));
    }

    @Test
    void addingAComment_doesNotWaitForTheDelivery() throws Exception {
        RECORDER.block();

        long start = System.nanoTime();
        commentService.add(post.id(), reader.id(), new CommentRequest("Fast answer"));
        long millis = (System.nanoTime() - start) / 1_000_000;

        // the delivery is still blocked, yet the comment is saved and the call has returned
        assertTrue(RECORDER.deliveries.isEmpty());
        assertEquals(1, commentRepository.countByPostId(post.id()));
        assertTrue(millis < 2_000, "took " + millis + " ms");

        RECORDER.release();
        assertEquals("COMMENT", RECORDER.awaitOne().notification().type());
    }

    record Delivery(Notification notification, String thread) {
    }

    static class Recorder implements NotificationChannel {
        final List<Delivery> deliveries = new CopyOnWriteArrayList<>();
        volatile CountDownLatch gate = new CountDownLatch(0);

        @Override
        public void deliver(Notification notification) {
            try {
                gate.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            deliveries.add(new Delivery(notification, Thread.currentThread().getName()));
        }

        void clear() {
            deliveries.clear();
        }

        void block() {
            gate = new CountDownLatch(1);
        }

        void release() {
            gate.countDown();
        }

        Delivery awaitOne() throws InterruptedException {
            long deadline = System.currentTimeMillis() + 5_000;
            while (deliveries.isEmpty() && System.currentTimeMillis() < deadline) {
                Thread.sleep(10);
            }
            assertEquals(1, deliveries.size(), "deliveries: " + deliveries);
            return deliveries.get(0);
        }
    }
}
