package com.roxiun.mellow.net;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Bounded lifetime-owned lookup tracker: retains successes, allows one delayed retry,
 * and rejects invalidated completions.
 */
public final class LookupTracker<K> {

    private static final long RETRY_DELAY_MS = 30_000L;
    private static final int MAX_ATTEMPTS = 2;
    private static final int MAX_ENTRIES = 4096;

    private final Map<K, Attempt> entries = new LinkedHashMap<>(64, 0.75f, true);
    private final LongSupplier clock;

    public LookupTracker() {
        this(System::currentTimeMillis);
    }

    public LookupTracker(LongSupplier clock) {
        this.clock = clock == null ? System::currentTimeMillis : clock;
    }

    public static final class Attempt {
        private int count;
        private long retryAt;
        private boolean pending;
        private boolean done;
    }

    public synchronized Attempt begin(K key) {
        Attempt previous = entries.get(key);
        if (previous != null && (previous.pending || previous.done
            || previous.count >= MAX_ATTEMPTS || clock.getAsLong() < previous.retryAt)) {
            return null;
        }
        Attempt next = new Attempt();
        next.count = previous == null ? 1 : previous.count + 1;
        next.pending = true;
        entries.put(key, next);
        pruneIfNeeded();
        return next;
    }

    public synchronized boolean finish(K key, Attempt attempt, boolean success) {
        return finish(key, attempt, success, RETRY_DELAY_MS);
    }

    public synchronized boolean finish(K key, Attempt attempt, boolean success, long retryDelayMillis) {
        if (entries.get(key) != attempt) {
            return false;
        }
        attempt.pending = false;
        attempt.done = success;
        attempt.retryAt = clock.getAsLong() + Math.max(RETRY_DELAY_MS, retryDelayMillis);
        return true;
    }

    public synchronized boolean finished(K key) {
        Attempt attempt = entries.get(key);
        return attempt != null && !attempt.pending && (attempt.done || attempt.count >= MAX_ATTEMPTS);
    }

    public synchronized boolean isCurrent(K key, Attempt attempt) {
        return entries.get(key) == attempt;
    }

    public synchronized void remove(K key) {
        entries.remove(key);
    }

    public synchronized void clear() {
        entries.clear();
    }

    private void pruneIfNeeded() {
        if (entries.size() <= MAX_ENTRIES) {
            return;
        }
        Iterator<Map.Entry<K, Attempt>> it = entries.entrySet().iterator();
        while (entries.size() > MAX_ENTRIES && it.hasNext()) {
            if (!it.next().getValue().pending) {
                it.remove();
            }
        }
    }
}
