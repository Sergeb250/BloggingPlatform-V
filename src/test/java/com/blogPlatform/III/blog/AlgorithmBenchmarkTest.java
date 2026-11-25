package com.blogPlatform.III.blog;

import com.blogPlatform.III.blog.activity.TopK;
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
                // what production does: Phase IV scan vs the Phase V moderator (scan below 100 words, walk above)
                compare("Moderator, Phase IV vs Phase V, " + size + " banned words (x100)", "Phase IV scan",
                        "Phase V adaptive", "ms",
                        () -> repeat(100, () -> ContentModerator.findBannedWordByScanning(text, words)),
                        () -> repeat(100, () -> ContentModerator.findBannedWord(text, wordList)));
            }
        }
        ContentModerator.WordList realWords = ContentModerator.WordList.of(Set.of("spam", "scam", "casino"));

        // 3. top 10 of 100,000 scores (trending)
        List<Double> scores = new ArrayList<>();
        for (int i = 0; i < 100_000; i++) {
            scores.add(random.nextDouble() * 1_000);
        }
        assertEquals(TopK.largestBySorting(scores, 10, Comparator.naturalOrder()),
                TopK.largest(scores, 10, Comparator.naturalOrder()));
        compare("Top 10 of 100,000 scores (trending)", "full sort", "min-heap of 10", "ms",
                () -> TopK.largestBySorting(scores, 10, Comparator.naturalOrder()),
                () -> TopK.largest(scores, 10, Comparator.naturalOrder()));

        // 4. moderating 200,000 short comments: one thread vs a parallel stream on all cores
        List<String> comments = new ArrayList<>();
        for (int i = 0; i < 200_000; i++) {
            comments.add(randomText(80) + (i % 1_000 == 0 ? " casino" : ""));
        }
        long sequentialRejected = comments.stream()
                .filter(c -> ContentModerator.findBannedWord(c, realWords) != null).count();
        long parallelRejected = comments.parallelStream()
                .filter(c -> ContentModerator.findBannedWord(c, realWords) != null).count();
        assertEquals(sequentialRejected, parallelRejected);
        compare("Moderate 200,000 comments", "sequential stream", "parallel stream", "ms",
                () -> comments.stream().filter(c -> ContentModerator.findBannedWord(c, realWords) != null).count(),
                () -> comments.parallelStream().filter(c -> ContentModerator.findBannedWord(c, realWords) != null)
                        .count());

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
