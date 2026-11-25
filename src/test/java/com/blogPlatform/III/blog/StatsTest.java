package com.blogPlatform.III.blog;

import com.blogPlatform.III.blog.config.AsyncConfig;
import com.blogPlatform.III.blog.dto.request.*;
import com.blogPlatform.III.blog.dto.response.PostResponse;
import com.blogPlatform.III.blog.dto.response.StatsResponse;
import com.blogPlatform.III.blog.dto.response.UserResponse;
import com.blogPlatform.III.blog.entity.PostStatus;
import com.blogPlatform.III.blog.service.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

// Phase V, story 2.1: statistics with CompletableFuture. Not @Transactional: the parallel queries run on other
// threads with their own connections and only see committed data, like in production.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class StatsTest {

    @Autowired StatsService statsService;
    @Autowired UserService userService;
    @Autowired PostService postService;
    @Autowired CommentService commentService;
    @Autowired ReviewService reviewService;
    @Autowired JdbcTemplate jdbc;
    @Autowired CacheManager cacheManager;
    @Autowired MockMvc mockMvc;
    @Autowired @Qualifier(AsyncConfig.ANALYTICS) ThreadPoolTaskExecutor analyticsExecutor;

    UserResponse author;
    UserResponse reader;
    PostResponse post;

    @BeforeEach
    void setUp() throws Exception {
        cleanUp();
        author = userService.register(new UserRequest("author", "author@test.com", "secret123"));
        reader = userService.register(new UserRequest("reader", "reader@test.com", "secret123"));
        post = postService.create(author.id(), new PostRequest("First", "Text", PostStatus.PUBLISHED, List.of("java")));
        postService.create(author.id(), new PostRequest("Second", "Text", PostStatus.PUBLISHED, null));
        postService.create(author.id(), new PostRequest("Draft", "Text", PostStatus.DRAFT, null));
        commentService.add(post.id(), reader.id(), new CommentRequest("Nice"));
        commentService.add(post.id(), author.id(), new CommentRequest("Thanks"));
        reviewService.add(post.id(), reader.id(), new ReviewRequest(4, null));
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("DELETE FROM users");
        jdbc.update("DELETE FROM tags");
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    @Test
    void stats_countEverything() {
        StatsResponse stats = statsService.getStats();

        assertEquals(new StatsResponse(2, 3, 2, 1, 2, 1, 1, 4.0), stats);
    }

    @Test
    void stats_runTheirQueriesInParallel_onTheAnalyticsPool() throws Exception {
        long before = analyticsExecutor.getThreadPoolExecutor().getCompletedTaskCount();

        statsService.getStats();

        // 5 independent queries: users, posts by status, comments, reviews (count + average), tags
        long deadline = System.currentTimeMillis() + 2_000;
        while (analyticsExecutor.getThreadPoolExecutor().getCompletedTaskCount() < before + 5
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(10);
        }
        assertEquals(before + 5, analyticsExecutor.getThreadPoolExecutor().getCompletedTaskCount());
    }

    @Test
    void dashboard_isCached_whileFreshStatsAreNot() throws Exception {
        StatsResponse cached = statsService.getDashboardStats();

        commentService.add(post.id(), reader.id(), new CommentRequest("One more"));

        assertEquals(cached, statsService.getDashboardStats());
        assertEquals(cached.comments() + 1, statsService.getStats().comments());
    }

    @Test
    void endpoint_answersAsynchronously_withTheCommittedCounts() throws Exception {
        MvcResult started = mockMvc.perform(get("/api/stats").with(user("reader").roles("READER")))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.users").value(2))
                .andExpect(jsonPath("$.data.posts").value(3))
                .andExpect(jsonPath("$.data.comments").value(2))
                .andExpect(jsonPath("$.data.averageRating").value(4.0));
    }

    @Test
    void endpoint_stillNeedsALogin() throws Exception {
        mockMvc.perform(get("/api/stats")).andExpect(status().isUnauthorized());
    }
}
