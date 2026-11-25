package com.blogPlatform.III.blog.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

// Three bounded pools, one per kind of work, so one kind can never take the threads of another:
// - analytics: database queries that run in parallel (StatsService); sized against the connection pool
// - notifications: fire-and-forget @Async work after a commit (NotificationService)
// - web: async controllers (CompletableFuture results): the Tomcat request thread is released while they run
@Slf4j
@Configuration
@EnableAsync
@RequiredArgsConstructor
public class AsyncConfig implements AsyncConfigurer, WebMvcConfigurer {

    public static final String ANALYTICS = "analyticsExecutor";
    public static final String NOTIFICATIONS = "notificationExecutor";
    public static final String WEB = "webAsyncExecutor";

    private final AsyncProperties properties;

    @Bean(ANALYTICS)
    public ThreadPoolTaskExecutor analyticsExecutor() {
        return pool("analytics-", properties.analytics());
    }

    @Bean(NOTIFICATIONS)
    public ThreadPoolTaskExecutor notificationExecutor() {
        return pool("notify-", properties.notifications());
    }

    @Bean(WEB)
    public ThreadPoolTaskExecutor webAsyncExecutor() {
        return pool("web-async-", properties.web());
    }

    // @Async without a pool name
    @Override
    public Executor getAsyncExecutor() {
        return notificationExecutor();
    }

    // a void @Async method has no caller to throw to: its failure is logged here
    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return (ex, method, params) -> log.error("Async task {} failed", method.getName(), ex);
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
