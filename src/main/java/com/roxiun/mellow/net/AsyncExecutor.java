package com.roxiun.mellow.net;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class AsyncExecutor {

    private static final Logger LOGGER = LogManager.getLogger("Mellow");
    private static final AsyncExecutor INSTANCE = new AsyncExecutor();

    private final ExecutorService profileIoExecutor = boundedPool(6, "Mellow-ProfileIO");
    private final ExecutorService commandExecutor = boundedPool(4, "Mellow-Command");
    private final ExecutorService supplementalIoExecutor = boundedPool(6, "Mellow-SupplementalIO");
    private final ExecutorService replayIoExecutor = boundedPool(1, "Mellow-ReplayIO");

    private AsyncExecutor() {}

    public static AsyncExecutor getInstance() {
        return INSTANCE;
    }

    public ExecutorService supplementalPool() {
        return supplementalIoExecutor;
    }

    public void profileIo(Runnable task) {
        submit(profileIoExecutor, task);
    }

    public void command(Runnable task) {
        submit(commandExecutor, task);
    }

    public void supplementalIo(Runnable task) {
        submit(supplementalIoExecutor, task);
    }

    public void replayIo(Runnable task) {
        submit(replayIoExecutor, task);
    }

    public void shutdownReplayIoAndAwait() {
        profileIoExecutor.shutdownNow();
        commandExecutor.shutdownNow();
        supplementalIoExecutor.shutdownNow();
        replayIoExecutor.shutdown();
        try {
            if (!replayIoExecutor.awaitTermination(10, TimeUnit.SECONDS)) {
                LOGGER.warn("Timed out waiting for replay I/O to finish on shutdown");
                replayIoExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            replayIoExecutor.shutdownNow();
        }
    }

    private static void submit(ExecutorService executor, Runnable task) {
        if (task == null) {
            return;
        }
        executor.execute(() -> {
            try {
                task.run();
            } catch (Exception e) {
                LOGGER.error("Background task failed", e);
            }
        });
    }

    private static ExecutorService boundedPool(int threads, String prefix) {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
            threads,
            threads,
            60L,
            TimeUnit.SECONDS,
            new LinkedBlockingQueue<>(),
            namedFactory(prefix)
        );
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    private static ThreadFactory namedFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + "-" + counter.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        };
    }
}
