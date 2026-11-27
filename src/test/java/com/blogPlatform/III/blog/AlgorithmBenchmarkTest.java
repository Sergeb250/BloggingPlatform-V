package com.blogPlatform.III.blog;

import com.blogPlatform.III.blog.util.TopK;
import com.blogPlatform.III.blog.service.ContentModerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Phase V, story 4.2: old vs new algorithm, same input, same machine. Not part of the normal test run:
//   mvnw test -Dtest=AlgorithmBenchmarkTest -Dbenchmark=true
// Each measurement: warm-up runs first (the JIT compiles the code), then the median of the measured runs.
// Results: target/perf-results/algorithms.csv
@EnabledIfSystemProperty(named = "benchmark", matches = "true")
class AlgorithmBenchmarkTest {

    static final Path OUT = Path.of("target", "perf-results", "algorithms.csv");
    static final String[] VOCABULARY = {
            "spring", "java", "post", "comment", "review", "cache", "thread", "pool", "query", "index", "great",
            "explained", "simple", "fast", "slow", "database", "server", "request", "answer", "async", "future",
            "lock", "queue", "stream", "heap", "sort", "search", "token", "user", "author", "reader", "blog",
            "write", "read", "test", "build", "deploy", "docker", "mysql", "metrics", "latency", "memory"};

    final Random random = new Random(42);
    final List<String> rows = new ArrayList<>();

    @Test
    void benchmarks() throws IOException {
        rows.add("benchmark,before,after,unit,before_value,after_value,speedup");

        // 1. moderation of a 10 KB text without banned words (the worst case: every word is checked), for growing
        //    lists of banned words: the old scan grows with the list, the HashSet walk does not
        String text = randomText(10_000);
        for (int size : new int[]{3, 10, 30, 100, 300, 1_000}) {
            List<String> words = new ArrayList<>(List.of("spam", "scam", "casino"));
            for (int i = words.size(); i < size; i++) {
                words.add("bannedword" + i);   // 7 to 13 letters, like real words of a moderation list
            }
            ContentModerator.WordList wordList = ContentModerator.WordList.of(words);
            assertEquals(ContentModerator.findBannedWordByScanning(text, words),
                    ContentModerator.findBannedWordByWalking(text, wordList));
            compare("Moderation of a 10 KB text, " + size + " banned words (x100)", "scan per word",
                    "HashSet walk", "ms",
                    () -> repeat(100, () -> ContentModerator.findBannedWordByScanning(text, words)),
                    () -> repeat(100, () -> ContentModerator.findBannedWordByWalking(text, wordList)));
            if (size == 3 || size == 1_000) {
                // what production does for every new or edited post: Phase IV scan vs the Phase V moderator
                // (scan below 100 words, walk above)
                compare("Moderator, Phase IV vs Phase V, " + size + " banned words (x100)", "Phase IV scan",
                        "Phase V adaptive", "ms",
                        () -> repeat(100, () -> ContentModerator.findBannedWordByScanning(text, words)),
                        () -> repeat(100, () -> ContentModerator.findBannedWord(text, wordList)));
            }
        }
        // 2. the security report's top 5 endpoints / users: one counter per user, so the list grows with the traffic
        //    (1,000 users in the load test). Full sort then take 5 (Phase IV) vs a min-heap of 5 (Phase V)
        for (int counters : new int[]{1_000, 100_000}) {
            List<Long> counts = new ArrayList<>();
            for (int i = 0; i < counters; i++) {
                counts.add((long) random.nextInt(1_000_000));
            }
            assertEquals(TopK.largestBySorting(counts, 5, Comparator.naturalOrder()),
                    TopK.largest(counts, 5, Comparator.naturalOrder()));
            compare(String.format(Locale.ROOT, "Top 5 of %,d counters (security report)", counters), "full sort",
                    "min-heap of 5", "ms",
                    () -> TopK.largestBySorting(counts, 5, Comparator.naturalOrder()),
                    () -> TopK.largest(counts, 5, Comparator.naturalOrder()));
        }

        Files.createDirectories(OUT.getParent());
        Files.write(OUT, rows);
        rows.forEach(System.out::println);
    }

    private void compare(String name, String before, String after, String unit,
                         Supplier<Object> beforeTask, Supplier<Object> afterTask) {
        double beforeMs = medianMillis(beforeTask);
        double afterMs = medianMillis(afterTask);
        rows.add(String.format(Locale.ROOT, "\"%s\",%s,%s,%s,%.3f,%.3f,%.1f",
                name, before, after, unit, beforeMs, afterMs, beforeMs / afterMs));
    }

    // 5 warm-up runs, then the median of 15 runs
    private static double medianMillis(Supplier<Object> task) {
        Object sink = null;
        for (int i = 0; i < 5; i++) {
            sink = task.get();
        }
        double[] runs = new double[15];
        for (int i = 0; i < runs.length; i++) {
            long start = System.nanoTime();
            sink = task.get();
            runs[i] = (System.nanoTime() - start) / 1e6;
        }
        Arrays.sort(runs);
        if (sink == null) {
            System.out.print("");
        }
        return runs[runs.length / 2];
    }

    private static Object repeat(int times, Supplier<String> task) {
        String last = null;
        for (int i = 0; i < times; i++) {
            last = task.get();
        }
        return last;
    }

    private String randomText(int length) {
        StringBuilder text = new StringBuilder(length + 16);
        while (text.length() < length) {
            text.append(VOCABULARY[random.nextInt(VOCABULARY.length)]).append(random.nextInt(8) == 0 ? ". " : " ");
        }
        return text.toString();
    }
}
