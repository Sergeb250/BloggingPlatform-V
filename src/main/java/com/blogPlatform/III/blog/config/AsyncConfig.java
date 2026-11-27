package com.blogPlatform.III.blog.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.concurrent.ThreadPoolExecutor;

// Two bounded pools for the statistics endpoint (bottleneck B2), one per kind of work, so one can never take the
// threads of the other:
// - analytics: the statistics queries that run in parallel (StatsService); sized against the connection pool
// - web: async controllers (CompletableFuture results): the Tomcat request thread is released while they run
@Configuration
@RequiredArgsConstructor
public class AsyncConfig implements WebMvcConfigurer {

    public static final String ANALYTICS = "analyticsExecutor";
    public static final String WEB = "webAsyncExecutor";

    private final AsyncProperties properties;

    @Bean(ANALYTICS)
    public ThreadPoolTaskExecutor analyticsExecutor() {
        return pool("analytics-", properties.analytics());
    }

    @Bean(WEB)
    public ThreadPoolTaskExecutor webAsyncExecutor() {
        return pool("web-async-", properties.web());
    }

    @Override
    public void configureAsyncSupport(AsyncSupportConfigurer configurer) {
        configurer.setTaskExecutor(webAsyncExecutor());
        configurer.setDefaultTimeout(30_000);
    }

    private static ThreadPoolTaskExecutor pool(String threadNamePrefix, AsyncProperties.Pool pool) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix(threadNamePrefix);
        executor.setCorePoolSize(pool.coreSize());
        executor.setMaxPoolSize(pool.maxSize());
        executor.setQueueCapacity(pool.queueCapacity());
        // when the queue is full the caller runs the task itself: it slows down (back-pressure), nothing is lost
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        // on shutdown, queued and running tasks finish first (for at most 10 s)
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }
}
