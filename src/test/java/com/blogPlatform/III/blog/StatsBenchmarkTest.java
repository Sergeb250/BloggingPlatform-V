package com.blogPlatform.III.blog;

import com.blogPlatform.III.blog.dto.response.StatsResponse;
import com.blogPlatform.III.blog.entity.PostStatus;
import com.blogPlatform.III.blog.repository.*;
import com.blogPlatform.III.blog.service.StatsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Phase V, story 4.2: statistics before (8 queries one after another in one REPEATABLE_READ transaction, the Phase IV
// code) and after (5 independent queries in parallel). Reads only. Needs the seeded database:
//   mvnw test -Dtest=StatsBenchmarkTest -Dbenchmark=true -Dspring.datasource.url=jdbc:mysql://localhost:3306/blog_db
@EnabledIfSystemProperty(named = "benchmark", matches = "true")
@SpringBootTest
@ActiveProfiles("test")
class StatsBenchmarkTest {

    static final Path OUT = Path.of("target", "perf-results", "stats-benchmark.csv");

    @Autowired StatsService statsService;
    @Autowired UserRepository userRepository;
    @Autowired PostRepository postRepository;
    @Autowired CommentRepository commentRepository;
    @Autowired ReviewRepository reviewRepository;
    @Autowired TagRepository tagRepository;
    @Autowired PlatformTransactionManager transactionManager;

    @Test
    void sequentialVersusParallel() throws IOException {
        TransactionTemplate snapshot = new TransactionTemplate(transactionManager);
        snapshot.setReadOnly(true);
        snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        Supplier<StatsResponse> before = () -> snapshot.execute(status -> phaseFourStats());
        Supplier<StatsResponse> after = statsService::getStats;

        assertEquals(before.get(), after.get());   // same numbers (the data is not changing)

        double beforeMs = medianMillis(before);
        double afterMs = medianMillis(after);
        List<String> rows = List.of("benchmark,before,after,unit,before_value,after_value,speedup",
                String.format(Locale.ROOT, "\"Statistics on the seeded database\",8 sequential queries,"
                        + "5 parallel queries,ms,%.1f,%.1f,%.1f", beforeMs, afterMs, beforeMs / afterMs));
        Files.createDirectories(OUT.getParent());
        Files.write(OUT, rows);
        rows.forEach(System.out::println);
    }

    // the Phase IV StatsService.getStats, unchanged
    private StatsResponse phaseFourStats() {
        long posts = postRepository.count();
        long published = postRepository.countByStatus(PostStatus.PUBLISHED);
        long drafts = postRepository.countByStatus(PostStatus.DRAFT);
        Double average = reviewRepository.findAverageRating();
        return new StatsResponse(userRepository.count(), posts, published, drafts, commentRepository.count(),
                reviewRepository.count(), tagRepository.count(),
                average == null ? 0.0 : Math.round(average * 100) / 100.0);
    }

    // 3 warm-up runs, then the median of 15
    private static double medianMillis(Supplier<StatsResponse> task) {
        for (int i = 0; i < 3; i++) {
            task.get();
        }
        double[] runs = new double[15];
        for (int i = 0; i < runs.length; i++) {
            long start = System.nanoTime();
            task.get();
            runs[i] = (System.nanoTime() - start) / 1e6;
        }
        Arrays.sort(runs);
        return runs[runs.length / 2];
    }
}
