package com.blogPlatform.III.blog.aop;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

// Times every service and repository method. Slow calls are logged (SLOW ... took N ms); every call is also recorded
// in the Micrometer timer "blog.method.duration" (tag "method"), visible in /actuator/metrics. The cache aspect runs
// first, so a cache hit never reaches this one: only real work is timed.
@Slf4j
@Aspect
@Component
public class PerformanceAspect {

    @Value("${app.performance.slow-threshold-ms:300}")
    private long slowThresholdMs;

    private final MeterRegistry registry;

    public PerformanceAspect(MeterRegistry registry) {
        this.registry = registry;
    }

    @Around("within(com.blogPlatform.III.blog.service..*) "
            + "|| execution(* org.springframework.data.repository.Repository+.*(..))")
    public Object measure(ProceedingJoinPoint joinPoint) throws Throwable {
        long start = System.nanoTime();
        try {
            return joinPoint.proceed();
        } finally {
            long nanos = System.nanoTime() - start;
            long ms = nanos / 1_000_000;
            String method = joinPoint.getSignature().toShortString();

            Timer.builder("blog.method.duration")
                    .description("Time spent in a service or repository method")
                    .tag("method", method)
                    .register(registry)
                    .record(nanos, TimeUnit.NANOSECONDS);

            if (ms >= slowThresholdMs) {
                log.warn("SLOW {} took {} ms", method, ms);
            } else {
                log.debug("{} took {} ms", method, ms);
            }
        }
    }
}
