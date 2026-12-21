package com.roxiun.mellow.net;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Bounded LRU cache with in-flight request deduplication, expired-first eviction,
 * and separate success/failure TTLs. Invalidation detaches pending writes cleanly.
 */
public final class RequestCache<K, V> {

    /** Retain entries until explicit invalidation or capacity eviction. */
    public static final long NO_EXPIRY = Long.MAX_VALUE;

    private final Map<K, Entry<V>> entries = new LinkedHashMap<>(16, 0.75f, true);
    private final int capacity;
    private final long successTtl;
    private final long failureTtl;
    private final Predicate<V> successful;
    private final LongSupplier clock;

    public RequestCache(int capacity, long successTtl, long failureTtl, Predicate<V> successful) {
        this(capacity, successTtl, failureTtl, successful, System::currentTimeMillis);
    }

    public RequestCache(
        int capacity,
        long successTtl,
        long failureTtl,
        Predicate<V> successful,
        LongSupplier clock
    ) {
        this.capacity = Math.max(1, capacity);
        this.successTtl = successTtl;
        this.failureTtl = failureTtl;
        this.successful = successful == null ? value -> value != null : successful;
        this.clock = clock == null ? System::currentTimeMillis : clock;
    }

    /** The winning caller performs I/O; concurrent callers share its future. Never call on the render thread. */
    public V get(K key, Supplier<V> fetch) {
        return getAll(
            Collections.singleton(key),
            missing -> Collections.singletonMap(key, fetch.get())
        ).get(key);
    }

    /** Reserves cache misses together so roster requests can use provider batch endpoints. */
    public Map<K, V> getAll(Set<K> keys, Function<Set<K>, Map<K, V>> fetch) {
        Map<K, Entry<V>> selected = new LinkedHashMap<>();
        Map<K, Entry<V>> owned = new LinkedHashMap<>();
        synchronized (this) {
            long now = clock.getAsLong();
            for (K key : keys) {
                Entry<V> entry = entries.get(key);
                if (entry == null || (entry.future.isDone() && entry.expiresAt <= now)) {
                    entry = new Entry<>();
                    entries.put(key, entry);
                    owned.put(key, entry);
                }
                selected.put(key, entry);
            }
            evictIfNeeded(now);
        }
        if (!owned.isEmpty()) {
            try {
                Map<K, V> values = fetch.apply(owned.keySet());
                if (values == null) {
                    throw new IllegalStateException("Batch fetch returned null");
                }
                for (K key : owned.keySet()) {
                    if (!values.containsKey(key)) {
                        throw new IllegalStateException("Batch omitted a requested result: " + key);
                    }
                }
                long now = clock.getAsLong();
                for (Map.Entry<K, Entry<V>> item : owned.entrySet()) {
                    V value = values.get(item.getKey());
                    Entry<V> entry = item.getValue();
                    long ttl = successful.test(value) ? successTtl : failureTtl;
                    entry.expiresAt = computeExpiry(now, ttl);
                    entry.future.complete(value);
                }
            } catch (Throwable error) {
                synchronized (this) {
                    for (Map.Entry<K, Entry<V>> item : owned.entrySet()) {
                        entries.remove(item.getKey(), item.getValue());
                    }
                }
                for (Entry<V> entry : owned.values()) {
                    entry.future.completeExceptionally(error);
                }
            }
        }
        Map<K, V> result = new LinkedHashMap<>();
        for (Map.Entry<K, Entry<V>> entry : selected.entrySet()) {
            result.put(entry.getKey(), entry.getValue().future.join());
        }
        return result;
    }

    /** Non-blocking read of a fresh completed entry (safe on render/tick threads). */
    public synchronized V getIfFresh(K key) {
        if (key == null) {
            return null;
        }
        Entry<V> entry = entries.get(key);
        if (entry == null || !entry.future.isDone() || entry.future.isCompletedExceptionally()) {
            return null;
        }
        long now = clock.getAsLong();
        if (entry.expiresAt <= now) {
            entries.remove(key, entry);
            return null;
        }
        return entry.future.getNow(null);
    }

    /** Inserts a pre-computed value directly into the cache. */
    public synchronized void put(K key, V value) {
        if (key == null) {
            return;
        }
        long now = clock.getAsLong();
        Entry<V> entry = new Entry<>();
        long ttl = successful.test(value) ? successTtl : failureTtl;
        entry.expiresAt = computeExpiry(now, ttl);
        entry.future.complete(value);
        entries.put(key, entry);
        evictIfNeeded(now);
    }

    public synchronized void remove(K key) {
        if (key != null) {
            entries.remove(key);
        }
    }

    public synchronized void removeMatching(Predicate<K> matcher) {
        if (matcher != null) {
            entries.keySet().removeIf(matcher);
        }
    }

    public synchronized void clear() {
        entries.clear();
    }

    public synchronized int size() {
        return entries.size();
    }

    private void evictIfNeeded(long now) {
        if (entries.size() <= capacity) {
            return;
        }
        // First sweep expired completed entries.
        Iterator<Map.Entry<K, Entry<V>>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Entry<V> entry = it.next().getValue();
            if (entry.future.isDone() && entry.expiresAt <= now) {
                it.remove();
            }
        }
        // Then evict least-recently-used completed entries (never evict active in-flight work).
        if (entries.size() > capacity) {
            Iterator<Map.Entry<K, Entry<V>>> lru = entries.entrySet().iterator();
            while (entries.size() > capacity && lru.hasNext()) {
                if (lru.next().getValue().future.isDone()) {
                    lru.remove();
                }
            }
        }
    }

    private static long computeExpiry(long now, long ttl) {
        if (ttl == NO_EXPIRY) {
            return Long.MAX_VALUE;
        }
        if (ttl <= 0L) {
            return now;
        }
        return now > Long.MAX_VALUE - ttl ? Long.MAX_VALUE : now + ttl;
    }

    private static final class Entry<V> {
        final CompletableFuture<V> future = new CompletableFuture<>();
        volatile long expiresAt = Long.MAX_VALUE;
    }
}
