package com.blogPlatform.III.blog;

import com.blogPlatform.III.blog.dto.request.*;
import com.blogPlatform.III.blog.dto.response.PostResponse;
import com.blogPlatform.III.blog.dto.response.UserResponse;
import com.blogPlatform.III.blog.entity.PostStatus;
import com.blogPlatform.III.blog.exception.DuplicateResourceException;
import com.blogPlatform.III.blog.notification.Notification;
import com.blogPlatform.III.blog.notification.NotificationChannel;
import com.blogPlatform.III.blog.notification.NotificationService;
import com.blogPlatform.III.blog.repository.CommentRepository;
import com.blogPlatform.III.blog.repository.PostRepository;
import com.blogPlatform.III.blog.repository.ReviewRepository;
import com.blogPlatform.III.blog.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

// Phase V, stories 2.2 and 3.1: many writers at the same moment on the real database (committed, not rolled back).
// No write may be lost, and no conflict may be resolved silently.
@SpringBootTest
@ActiveProfiles("test")
class ConcurrentWritesTest {

    static final Set<Long> NOTIFIED_COMMENTS = ConcurrentHashMap.newKeySet();
    static boolean registered;

    @Autowired UserService userService;
    @Autowired PostService postService;
    @Autowired CommentService commentService;
    @Autowired ReviewService reviewService;
    @Autowired NotificationService notificationService;
    @Autowired CommentRepository commentRepository;
    @Autowired ReviewRepository reviewRepository;
    @Autowired PostRepository postRepository;
    @Autowired JdbcTemplate jdbc;
    @Autowired CacheManager cacheManager;

    UserResponse author;
    PostResponse post;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        if (!registered) {
            // counts every comment notification, whatever its text
            notificationService.register(new NotificationChannel() {
                @Override
                public void deliver(Notification notification) {
                    if ("COMMENT".equals(notification.type())) {
                        NOTIFIED_COMMENTS.add(notification.id());
                    }
                }
            });
            registered = true;
        }
        NOTIFIED_COMMENTS.clear();
        author = userService.register(new UserRequest("author", "author@test.com", "secret123"));
        post = postService.create(author.id(), new PostRequest("Busy post", "Text", PostStatus.PUBLISHED, null));
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM tags");
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    @Test
    void manyUsersComment_atTheSameTime_noCommentAndNoNotificationIsLost() throws Exception {
        int threads = 20;
        int commentsEach = 10;
        List<UserResponse> readers = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            readers.add(userService.register(new UserRequest("reader" + i, "reader" + i + "@test.com", "secret123")));
        }

        Concurrently.run(threads, thread -> {
            for (int c = 0; c < commentsEach; c++) {
                commentService.add(post.id(), readers.get(thread).id(), new CommentRequest("Comment " + c));
            }
        });

        assertEquals(threads * commentsEach, commentRepository.countByPostId(post.id()));
        long deadline = System.currentTimeMillis() + 10_000;
        while (NOTIFIED_COMMENTS.size() < threads * commentsEach && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertEquals(threads * commentsEach, NOTIFIED_COMMENTS.size());
    }

    @Test
    void tenEditorsSaveTheSameVersion_exactlyOneWins_theOthersGetAConflict() throws Exception {
        AtomicInteger saved = new AtomicInteger();
        AtomicInteger conflicts = new AtomicInteger();

        Concurrently.run(10, thread -> {
            try {
                postService.update(post.id(), new PostUpdateRequest("Title " + thread, "Text " + thread, null, null,
                        post.version()));
                saved.incrementAndGet();
            } catch (OptimisticLockingFailureException e) {
                conflicts.incrementAndGet();
            }
        });

        assertEquals(1, saved.get());
        assertEquals(9, conflicts.get());
        assertEquals(post.version() + 1, postRepository.findById(post.id()).orElseThrow().getVersion());
    }

    @Test
    void oneUserReviewsTenTimesAtOnce_onlyOneReviewIsStored() throws Exception {
        UserResponse reader = userService.register(new UserRequest("reader", "reader@test.com", "secret123"));
        AtomicInteger refused = new AtomicInteger();

        Concurrently.run(10, thread -> {
            try {
                reviewService.add(post.id(), reader.id(), new ReviewRequest(5, "Review " + thread));
            } catch (DuplicateResourceException | DataIntegrityViolationException | ConcurrencyFailureException e) {
                // the check, or the unique key when several pass the check together (a duplicate-key error, or a
                // lock conflict while InnoDB checks the key): refused either way, never stored twice
                refused.incrementAndGet();
            }
        });

        assertEquals(1, reviewRepository.findByPostId(post.id(), org.springframework.data.domain.Pageable.unpaged())
                .getTotalElements());
        assertEquals(9, refused.get());
    }
}
