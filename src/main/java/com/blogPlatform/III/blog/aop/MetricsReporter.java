package com.blogPlatform.III.blog.aop;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

// Runtime metrics as one log line per interval (logs/metrics.log), next to the live view in /actuator/metrics:
// a load test leaves a time series behind that can be compared with the JMeter report and the VisualVM graphs.
@Component
public class MetricsReporter {

    private static final Logger log = LoggerFactory.getLogger("METRICS");

    private final MeterRegistry registry;
    private long lastCount;
    private double lastTotalMillis;
    private long lastNanos = System.nanoTime();

    public MetricsReporter(MeterRegistry registry) {
        this.registry = registry;
    }

    @Scheduled(fixedRateString = "${app.metrics.report-interval:60s}",
            initialDelayString = "${app.metrics.report-interval:60s}")
    public synchronized void report() {
        long count = 0;
        double totalMillis = 0;
        for (Timer timer : registry.find("http.server.requests").timers()) {
            count += timer.count();
            totalMillis += timer.totalTime(TimeUnit.MILLISECONDS);
        }
        long now = System.nanoTime();
        double seconds = Math.max(1e-3, (now - lastNanos) / 1e9);
        long requests = count - lastCount;
        double averageMillis = requests == 0 ? 0 : (totalMillis - lastTotalMillis) / requests;
        lastCount = count;
        lastTotalMillis = totalMillis;
        lastNanos = now;

        double heapBytes = registry.find("jvm.memory.used").tag("area", "heap").gauges().stream()
                .mapToDouble(Gauge::value).sum();

        log.info("requests={} throughput={}/s avg_ms={} cpu_pct={} heap_mb={} threads={} db_active={} db_pending={}",
                requests, round(requests / seconds), round(averageMillis), round(100 * gauge("process.cpu.usage")),
                Math.round(heapBytes / (1024 * 1024)), Math.round(gauge("jvm.threads.live")),
                Math.round(gauge("hikaricp.connections.active")), Math.round(gauge("hikaricp.connections.pending")));
    }

    private double gauge(String name) {
        Gauge gauge = registry.find(name).gauge();
        return gauge == null || Double.isNaN(gauge.value()) ? 0 : gauge.value();
    }

    private static double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
