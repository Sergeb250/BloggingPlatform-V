package com.blogPlatform.III.blog;

import com.blogPlatform.III.blog.dto.request.CommentRequest;
import com.blogPlatform.III.blog.dto.request.PostFilter;
import com.blogPlatform.III.blog.dto.response.CommentResponse;
import com.blogPlatform.III.blog.dto.response.PageResponse;
import com.blogPlatform.III.blog.dto.response.PostResponse;
import com.blogPlatform.III.blog.entity.Post;
import com.blogPlatform.III.blog.entity.PostStatus;
import com.blogPlatform.III.blog.entity.User;
import com.blogPlatform.III.blog.repository.PostRepository;
import com.blogPlatform.III.blog.repository.UserRepository;
import com.blogPlatform.III.blog.service.CommentService;
import com.blogPlatform.III.blog.service.PostService;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.CacheManager;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Phase V, stories 3.1 and 1.2 (bottleneck B3): the shared post and comment caches under real contention.
// The caches are Caffeine maps (built on ConcurrentHashMap); @Cacheable(sync = true) lets one thread compute a missing
// entry while the others for the same key wait. 32 threads ask for the same uncached page at the same moment: the
// database must be queried as if one thread had asked, and every thread must get the same, complete answer.
// Each test runs 5 times: a race that shows up only sometimes would fail one of the runs.
@SpringBootTest
@ActiveProfiles("test")
class ThreadSafetyTest {

    static final int THREADS = 32;
    static final PageRequest FIRST_10 = PageRequest.of(0, 10);
    static final PostFilter NO_FILTER = new PostFilter(null, null, null, null, null, null);

    @Autowired PostService postService;
    @Autowired CommentService commentService;
    @Autowired UserRepository userRepository;
    @Autowired PostRepository postRepository;
    @Autowired CacheManager cacheManager;
    @Autowired EntityManagerFactory entityManagerFactory;
    @Autowired JdbcTemplate jdbc;

    Statistics statistics;
    Post post;

    @BeforeEach
    void setUp() {
        cleanUp();
        statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();

        User author = new User();
        author.setUsername("author");
        author.setEmail("author@test.com");
        author.setPasswordHash("hash");
        userRepository.save(author);

        for (int i = 1; i <= 12; i++) {
            Post p = new Post();
            p.setAuthor(author);
            p.setTitle("Post " + i);
            p.setContent("Text " + i);
            p.setStatus(PostStatus.PUBLISHED);
            post = postRepository.save(p);
        }
        for (int i = 1; i <= 12; i++) {
            commentService.add(post.getId(), author.getId(), new CommentRequest("Comment " + i));
        }
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM tags");
        clearCaches();
    }

    @RepeatedTest(5)
    void postListPage_isComputedOnce_whenManyThreadsMissTheCacheAtOnce() throws Exception {
        long sqlForOneComputation = sqlFor(() -> postService.search(NO_FILTER, FIRST_10));
        clearCaches();
        List<PageResponse<PostResponse>> answers = new CopyOnWriteArrayList<>();

        statistics.clear();
        Concurrently.run(THREADS, thread -> answers.add(postService.search(NO_FILTER, FIRST_10)));

        assertEquals(sqlForOneComputation, statistics.getPrepareStatementCount(), "one computation, not " + THREADS);
        assertEquals(THREADS, answers.size());
        answers.forEach(answer -> {
            assertEquals(12, answer.totalElements());
            assertEquals(10, answer.content().size());
        });
    }

    @RepeatedTest(5)
    void commentPage_isComputedOnce_whenManyThreadsMissTheCacheAtOnce() throws Exception {
        long sqlForOneComputation = sqlFor(() -> commentService.getByPost(post.getId(), FIRST_10));
        clearCaches();
        List<PageResponse<CommentResponse>> answers = new CopyOnWriteArrayList<>();

        statistics.clear();
        Concurrently.run(THREADS, thread -> answers.add(commentService.getByPost(post.getId(), FIRST_10)));

        assertEquals(sqlForOneComputation, statistics.getPrepareStatementCount(), "one computation, not " + THREADS);
        assertEquals(THREADS, answers.size());
        answers.forEach(answer -> assertEquals(12, answer.totalElements()));
    }

    private long sqlFor(Runnable read) {
        clearCaches();
        statistics.clear();
        read.run();
        return statistics.getPrepareStatementCount();
    }

    private void clearCaches() {
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }
}
