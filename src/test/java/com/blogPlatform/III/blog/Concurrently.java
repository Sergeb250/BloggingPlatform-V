package com.blogPlatform.III.blog;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

// Runs a task on many threads that all start at the same moment (a start gate), so they really overlap,
// then waits for all of them and rethrows the first failure.
final class Concurrently {

    @FunctionalInterface
    interface Task {
        void run(int threadIndex) throws Exception;
    }

    private Concurrently() {
    }

    static void run(int threads, Task task) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                int index = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    task.run(index);
                    return null;
                }));
            }
            ready.await();
            start.countDown();
            for (Future<?> future : futures) {
                try {
                    future.get(60, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                    if (e.getCause() instanceof Exception cause) {
                        throw cause;
                    }
                    throw e;
                }
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
