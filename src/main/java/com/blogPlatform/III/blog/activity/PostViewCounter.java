package com.blogPlatform.III.blog.activity;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

// Post views, counted in memory and written in batches (write-behind): reading a post no longer writes to the
// database, and 1,000 views of one post become one UPDATE "view_count + 1000".
// Thread safety, with many request threads counting while the scheduler flushes:
// - ConcurrentHashMap.computeIfAbsent: one counter per post, even when two threads see a new post at once
// - LongAdder instead of AtomicLong or long++: increments from many threads go to separate cells (no lost update,
//   little contention); sumThenReset takes each cell with an atomic get-and-set, so an increment that happens
//   during the flush is either in this batch or in the next one, never lost
// - entries are never removed: removing a counter could drop an increment made between the read and the remove
@Slf4j
@Component
public class PostViewCounter {

    private final Map<Long, LongAdder> pending = new ConcurrentHashMap<>();
    private final JdbcTemplate jdbc;

    public PostViewCounter(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(Long postId) {
        pending.computeIfAbsent(postId, id -> new LongAdder()).increment();
    }

    // views counted since the last flush
    public long pending(Long postId) {
        LongAdder adder = pending.get(postId);
        return adder == null ? 0 : adder.sum();
    }

    @Scheduled(fixedDelayString = "${app.views.flush-interval:5s}")
    public void flush() {
        List<Object[]> rows = new ArrayList<>();
        pending.forEach((postId, adder) -> {
            long views = adder.sumThenReset();
            if (views > 0) {
                rows.add(new Object[]{views, postId});
            }
        });
        if (rows.isEmpty()) {
            return;
        }
        try {
            jdbc.batchUpdate("UPDATE posts SET view_count = view_count + ? WHERE post_id = ?", rows);
        } catch (DataAccessException e) {
            // put the views back: they are written with the next flush
            rows.forEach(row -> pending.computeIfAbsent((Long) row[1], id -> new LongAdder()).add((Long) row[0]));
            log.warn("Could not write {} post view counts, retrying at the next flush", rows.size(), e);
        }
    }

    @PreDestroy
    void flushOnShutdown() {
        flush();
    }
}
