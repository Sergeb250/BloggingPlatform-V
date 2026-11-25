# Phase 9 – Runtime metrics (story 5.1)

> *Collect and watch runtime metrics under stress.*

**In short:** the running app now reports its own numbers: Spring Boot Actuator and Micrometer for a live view, a
timer on every service and repository method, and one summary line per minute in `logs/metrics.log`. The access
log moved off the request thread.

Commit: `feat(metrics): expose Actuator metrics and write a metrics log`.

---

## 1. Actuator + Micrometer

**Where:** [`pom.xml`](../../pom.xml) (`spring-boot-starter-actuator`),
[`application.properties`](../../src/main/resources/application.properties),
[`security/SecurityConfig.java`](../../src/main/java/com/blogPlatform/III/blog/security/SecurityConfig.java)

| Code | What it does | Why |
|---|---|---|
| `spring-boot-starter-actuator` | adds `/actuator/*` and Micrometer (JVM, Tomcat, HikariCP, cache and executor metrics out of the box) | standard, no custom code for the usual metrics |
| `management.endpoints.web.exposure.include=health,info,metrics,caches` | only these endpoints are on the web | the others (env, heap dump, ...) could leak secrets |
| `management.metrics.distribution.percentiles.http.server.requests=0.5,0.9,0.95,0.99` | request time percentiles | an average hides the slow requests; p95 / p99 show them |
| `SecurityConfig`: `/actuator/health` `permitAll`; `/actuator/**` `hasRole("ADMIN")` | health is public, the rest admin only | a load balancer needs health without a login; metrics describe the system and stay private |

Useful metrics: `http.server.requests` (latency per endpoint), `executor.active` / `executor.queued` (the three
pools of phase 3), `hikaricp.connections.active` / `.pending` (the connection pool of phase 6), `cache.gets`
(hits / misses), `jvm.memory.used`, `jvm.threads.live`, `process.cpu.usage`, and our own `blog.method.duration`.

## 2. A timer per service and repository method

**Where:** [`aop/PerformanceAspect.java`](../../src/main/java/com/blogPlatform/III/blog/aop/PerformanceAspect.java)

| Code | What it does | Why |
|---|---|---|
| `@Around("within(..service..*) \|\| execution(* Repository+.*(..))")` | wraps every service and repository call | one place, no timing code in the services |
| `Timer.builder("blog.method.duration").tag("method", ...).register(registry).record(nanos)` | records each call in a Micrometer timer, one per method | shows **which** method is slow in `/actuator/metrics/blog.method.duration?tag=method:...` |
| `log.warn("SLOW {} took {} ms")` above `app.performance.slow-threshold-ms` (300) | logs slow calls (kept from Phase III) | a slow call is visible in the log even without metrics |
| the cache aspect runs first (`@EnableCaching(order = HIGHEST_PRECEDENCE)`) | a cache hit never reaches this aspect | only real work is timed |

## 3. One metrics line per minute

**Where:** [`aop/MetricsReporter.java`](../../src/main/java/com/blogPlatform/III/blog/aop/MetricsReporter.java),
logger `METRICS` → `logs/metrics.log` in [`logback-spring.xml`](../../src/main/resources/logback-spring.xml)

The shape of a line (the values here are only an illustration):

```
2026-11-25T14:03:00.000+01:00 requests=31842 throughput=530.7/s avg_ms=4.9 cpu_pct=21.3 heap_mb=412 threads=118 db_active=1 db_pending=0
```

| Code | What it does | Why |
|---|---|---|
| `@Scheduled(fixedRateString = "${app.metrics.report-interval:60s}") report()` | every minute, from the Micrometer registry: requests and throughput since the last line, average time, CPU, heap, threads, active and waiting connections | the live view disappears; this file stays after a load test and can be compared with the JMeter report and VisualVM |
| differences with the previous values (`lastCount`, `lastTotalMillis`) | per-interval numbers, not totals since start | shows how the load changes over time |
| `synchronized report()` | – | the fields are updated together |
| `METRICS_FILE`: daily rolling file, 30 days kept | – | same retention as the other logs |

## 4. Access log off the request thread

**Where:** [`logback-spring.xml`](../../src/main/resources/logback-spring.xml) (`ASYNC_ACCESS`)

| Code | What it does | Why |
|---|---|---|
| `AsyncAppender` with `queueSize 8192` in front of `ACCESS_FILE` | the request thread puts the line in a queue; a background thread writes the file | in the baseline Sampler, logging took about **26%** of the app's CPU and request threads queued on the file lock |
| `discardingThreshold 0`, `neverBlock false` | no line is ever dropped; a request waits only if 8,192 lines are already queued | the access log is used for security monitoring, so it must be complete |

## Tests

| Test | Checks |
|---|---|
| [`ActuatorTest`](../../src/test/java/com/blogPlatform/III/blog/ActuatorTest.java) | health is public; metrics need an admin; JVM memory and the thread pools are reported |
| [`SecurityEventsTest`](../../src/test/java/com/blogPlatform/III/blog/SecurityEventsTest.java) | the access file is behind the `AsyncAppender`, discards nothing, rolls daily and keeps 30 days |

## How to profile (the workflow)

README, section 7 ("Profiling workflow"): start with JMX → VisualVM (Monitor, Threads, Sampler) → load with
`run-load.ps1` → sampler and thread dump during the run → `/actuator/metrics` and `logs/metrics.log`.
