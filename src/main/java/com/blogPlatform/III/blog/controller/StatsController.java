package com.blogPlatform.III.blog.controller;

import com.blogPlatform.III.blog.config.AsyncConfig;
import com.blogPlatform.III.blog.dto.response.ApiResponse;
import com.blogPlatform.III.blog.dto.response.StatsResponse;
import com.blogPlatform.III.blog.service.StatsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

@Tag(name = "Stats", description = "Dashboard numbers")
@RestController
@RequestMapping("/api/stats")
public class StatsController {

    private final StatsService statsService;
    private final Executor webAsyncExecutor;

    public StatsController(StatsService statsService, @Qualifier(AsyncConfig.WEB) Executor webAsyncExecutor) {
        this.statsService = statsService;
        this.webAsyncExecutor = webAsyncExecutor;
    }

    @Operation(summary = "Platform statistics",
            description = "Counts of users, posts, comments, reviews, tags and the average rating. Computed "
                    + "asynchronously (5 queries in parallel) and cached for 30 s. Any logged-in user.")
    @PreAuthorize("isAuthenticated()")
    @GetMapping
    public CompletableFuture<ResponseEntity<ApiResponse<StatsResponse>>> getStats() {
        // async request handling: the Tomcat thread returns to the pool at once; the answer is written when the
        // future completes on the web-async pool
        return CompletableFuture.supplyAsync(statsService::getDashboardStats, webAsyncExecutor)
                .thenApply(stats -> ApiResponse.ok("Stats retrieved successfully", stats));
    }
}
