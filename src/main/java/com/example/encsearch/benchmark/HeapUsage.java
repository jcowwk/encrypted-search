package com.example.encsearch.benchmark;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.locks.LockSupport;

class HeapUsage {

    private static final MemoryMXBean MEMORY = ManagementFactory.getMemoryMXBean();
    private static final long BUDGET_NANOS = 500_000_000L;
    private static final long MIN_PAUSE_NANOS = 5_000_000L;
    private static final double MB = 1024.0 * 1024.0;

    private HeapUsage() {
    }

    static double measurePeakIncreaseMb(Runnable query) {
        long before = readAfterGc();
        CompletableFuture<Void> running = CompletableFuture.runAsync(() -> repeat(query));
        long peak = before;
        while (!running.isDone()) {
            long gcStartedAt = System.nanoTime();
            peak = Math.max(peak, readAfterGc());
            LockSupport.parkNanos(Math.max(MIN_PAUSE_NANOS, System.nanoTime() - gcStartedAt));
        }
        running.join();
        return (peak - before) / MB;
    }

    private static void repeat(Runnable query) {
        long startedAt = System.nanoTime();
        do {
            query.run();
        } while (System.nanoTime() - startedAt < BUDGET_NANOS);
    }

    private static long readAfterGc() {
        System.gc();
        return MEMORY.getHeapMemoryUsage().getUsed();
    }
}
