package com.roxiun.mellow.net;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import static org.junit.Assert.*;

public class RequestCacheTest {

    @Test
    public void sessionSuccessesNeverOverflowAndFailuresExpireByClock() {
        AtomicLong now = new AtomicLong(1_000L);
        RequestCache<String, String> cache = new RequestCache<>(
            4,
            RequestCache.NO_EXPIRY,
            5_000L,
            value -> !"failed".equals(value),
            now::get
        );

        assertEquals("known", cache.get("name", () -> "known"));
        assertEquals("failed", cache.get("missing", () -> "failed"));

        now.addAndGet(4_999L);
        assertEquals("failed", cache.get("missing", () -> { throw new AssertionError("should still be cached"); }));

        now.addAndGet(1L);
        assertEquals("recovered", cache.get("missing", () -> "recovered"));
        assertEquals("known", cache.get("name", () -> { throw new AssertionError("session entry expired"); }));
    }

    @Test
    public void evictsExpiredBeforeLiveEntriesAndUsesTrueLru() {
        AtomicLong now = new AtomicLong(1_000L);
        RequestCache<String, String> cache = new RequestCache<>(2, 10_000L, 1_000L, v -> true, now::get);

        cache.put("a", "1");
        cache.put("b", "2");
        // Touch "a" so "b" becomes least recently used.
        assertEquals("1", cache.getIfFresh("a"));
        cache.put("c", "3");

        assertEquals("1", cache.getIfFresh("a"));
        assertNull(cache.getIfFresh("b"));
        assertEquals("3", cache.getIfFresh("c"));

        // Expired entry is swept before evicting a live entry.
        now.addAndGet(10_000L);
        cache.put("d", "4");
        assertEquals(1, cache.size());
        assertEquals("4", cache.getIfFresh("d"));
    }

    @Test
    public void invalidationDetachesPendingWrite() throws Exception {
        RequestCache<String, String> cache = new RequestCache<>(10, 120_000L, 1_000L, v -> true);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch finish = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<String> old = executor.submit(() -> cache.get("uuid", () -> {
                started.countDown();
                try { finish.await(2, TimeUnit.SECONDS); } catch (InterruptedException e) { throw new RuntimeException(e); }
                return "old";
            }));
            assertTrue(started.await(2, TimeUnit.SECONDS));
            cache.clear();
            assertEquals("new", cache.get("uuid", () -> "new"));
            finish.countDown();
            assertEquals("old", old.get(2, TimeUnit.SECONDS));
            assertEquals("new", cache.get("uuid", () -> { throw new AssertionError("unexpected request"); }));
        } finally {
            finish.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    public void concurrentSingleLookupSharesPendingBatchAndExceptionsCleanUp() throws Exception {
        RequestCache<String, String> cache = new RequestCache<>(10, 120_000L, 1_000L, v -> true);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger requests = new AtomicInteger();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> batch = executor.submit(() -> cache.getAll(Collections.singleton("a"), keys -> {
                requests.incrementAndGet();
                started.countDown();
                try { release.await(2, TimeUnit.SECONDS); } catch (InterruptedException e) { throw new RuntimeException(e); }
                return Collections.singletonMap("a", "shared");
            }));
            assertTrue(started.await(2, TimeUnit.SECONDS));
            Future<String> single = executor.submit(() -> cache.get("a", () -> {
                requests.incrementAndGet();
                return "duplicate";
            }));
            release.countDown();
            batch.get(2, TimeUnit.SECONDS);
            assertEquals("shared", single.get(2, TimeUnit.SECONDS));
            assertEquals(1, requests.get());

            // Batch omitting a key fails atomically without leaving partial entries behind.
            try {
                cache.getAll(new LinkedHashSet<>(Arrays.asList("x", "y")), missing -> {
                    Map<String, String> partial = new LinkedHashMap<>();
                    partial.put("x", "only-x");
                    return partial;
                });
                fail("Expected missing batch result to fail");
            } catch (RuntimeException expected) {
            }
            assertNull(cache.getIfFresh("x"));
            assertNull(cache.getIfFresh("y"));
            assertEquals("ok", cache.get("x", () -> "ok"));
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }
}
