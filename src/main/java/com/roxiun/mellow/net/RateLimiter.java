package com.roxiun.mellow.net;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.LongSupplier;

/**
 * Reusable non-blocking sliding-window rate limiter and 429 cooldown tracker.
 * Supports Retry-After delta seconds and RFC-1123 HTTP dates plus exponential backoff.
 */
public final class RateLimiter {

    private final int maxRequests;
    private final long windowMs;
    private final long defaultCooldownMs;
    private final long minCooldownMs;
    private final long maxCooldownMs;
    private final boolean exponentialBackoff;
    private final LongSupplier clock;

    private final Deque<Long> requestTimes = new ArrayDeque<>();
    private long cooldownUntilMs;
    private int consecutiveRateLimits;

    public RateLimiter(
        int maxRequests,
        long windowMs,
        long defaultCooldownMs,
        long minCooldownMs,
        long maxCooldownMs,
        boolean exponentialBackoff,
        LongSupplier clock
    ) {
        this.maxRequests = maxRequests;
        this.windowMs = Math.max(1L, windowMs);
        this.defaultCooldownMs = Math.max(1L, defaultCooldownMs);
        this.minCooldownMs = Math.max(0L, minCooldownMs);
        this.maxCooldownMs = Math.max(this.defaultCooldownMs, maxCooldownMs);
        this.exponentialBackoff = exponentialBackoff;
        this.clock = clock == null ? System::currentTimeMillis : clock;
    }

    /** Sliding window with fixed min/max cooldown (e.g. Mowojang, Watcher). */
    public static RateLimiter slidingWindow(
        int maxRequests,
        long windowMs,
        long defaultCooldownMs,
        long minCooldownMs,
        long maxCooldownMs,
        LongSupplier clock
    ) {
        return new RateLimiter(
            Math.max(1, maxRequests),
            windowMs,
            defaultCooldownMs,
            minCooldownMs,
            maxCooldownMs,
            false,
            clock
        );
    }

    /** Cooldown-only limiter with Retry-After support and optional exponential backoff. */
    public static RateLimiter cooldownOnly(
        long defaultCooldownMs,
        long maxCooldownMs,
        boolean exponentialBackoff,
        LongSupplier clock
    ) {
        return new RateLimiter(
            0,
            60_000L,
            defaultCooldownMs,
            1_000L,
            maxCooldownMs,
            exponentialBackoff,
            clock
        );
    }

    public synchronized boolean tryAcquire() {
        long now = clock.getAsLong();
        if (now < cooldownUntilMs) {
            return false;
        }
        if (maxRequests > 0) {
            removeExpired(now);
            if (requestTimes.size() >= maxRequests) {
                return false;
            }
            requestTimes.addLast(now);
        }
        return true;
    }

    public synchronized boolean isCoolingDown() {
        return clock.getAsLong() < cooldownUntilMs;
    }

    public synchronized void recordSuccess() {
        consecutiveRateLimits = 0;
    }

    public synchronized void recordResponse(int statusCode, String retryAfter) {
        if (statusCode == 429) {
            recordRateLimit(retryAfter);
        } else if (statusCode >= 200 && statusCode < 300) {
            consecutiveRateLimits = 0;
        }
    }

    public synchronized void recordRateLimit(String retryAfter) {
        long now = clock.getAsLong();
        consecutiveRateLimits++;
        long parsed = parseRetryAfterMillis(retryAfter, now);
        long cooldown;
        if (parsed > 0L) {
            cooldown = clamp(parsed, minCooldownMs, maxCooldownMs);
        } else if (exponentialBackoff) {
            int shift = Math.min(consecutiveRateLimits - 1, 4);
            cooldown = Math.min(maxCooldownMs, defaultCooldownMs << shift);
        } else {
            cooldown = defaultCooldownMs;
        }
        cooldownUntilMs = Math.max(cooldownUntilMs, now + cooldown);
    }

    public synchronized long getRetryAfterMillis() {
        long now = clock.getAsLong();
        if (now < cooldownUntilMs) {
            return cooldownUntilMs - now;
        }
        if (maxRequests <= 0) {
            return 0L;
        }
        removeExpired(now);
        if (requestTimes.size() < maxRequests) {
            return 0L;
        }
        return Math.max(1L, windowMs - (now - requestTimes.peekFirst()));
    }

    public synchronized void reset() {
        requestTimes.clear();
        cooldownUntilMs = 0L;
        consecutiveRateLimits = 0;
    }

    private void removeExpired(long now) {
        while (!requestTimes.isEmpty() && now - requestTimes.peekFirst() >= windowMs) {
            requestTimes.removeFirst();
        }
    }

    private static long parseRetryAfterMillis(String header, long nowMs) {
        if (header == null) {
            return 0L;
        }
        String trimmed = header.trim();
        if (trimmed.isEmpty()) {
            return 0L;
        }
        try {
            long seconds = Long.parseLong(trimmed);
            return seconds > 0L ? seconds * 1_000L : 0L;
        } catch (NumberFormatException ignored) {
        }
        try {
            long targetMs = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant()
                .toEpochMilli();
            long delta = targetMs - nowMs;
            return delta > 0L ? delta : 0L;
        } catch (DateTimeParseException ignored) {
            return 0L;
        }
    }

    private static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }
}
