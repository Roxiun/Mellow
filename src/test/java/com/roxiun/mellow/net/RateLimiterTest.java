package com.roxiun.mellow.net;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import static org.junit.Assert.*;

public class RateLimiterTest {

    @Test
    public void slidingWindowEnforcesBudgetAndRecoversAfterWindow() {
        AtomicLong now = new AtomicLong(1_000L);
        RateLimiter limiter = RateLimiter.slidingWindow(2, 60_000L, 60_000L, 60_000L, 600_000L, now::get);

        assertTrue(limiter.tryAcquire());
        assertTrue(limiter.tryAcquire());
        assertFalse(limiter.tryAcquire());
        assertEquals(60_000L, limiter.getRetryAfterMillis());

        now.addAndGet(59_999L);
        assertFalse(limiter.tryAcquire());
        assertEquals(1L, limiter.getRetryAfterMillis());

        now.addAndGet(1L);
        assertTrue(limiter.tryAcquire());
    }

    @Test
    public void retryAfterDeltaSecondsAndHttpDateAreHonoredAndClamped() {
        AtomicLong now = new AtomicLong(10_000L);
        RateLimiter limiter = RateLimiter.slidingWindow(10, 60_000L, 60_000L, 60_000L, 600_000L, now::get);

        limiter.recordResponse(429, "90");
        assertFalse(limiter.tryAcquire());
        assertEquals(90_000L, limiter.getRetryAfterMillis());

        now.addAndGet(89_999L);
        assertFalse(limiter.tryAcquire());
        now.addAndGet(1L);
        assertTrue(limiter.tryAcquire());

        // Clamps above maxCooldownMs to 600s and below minCooldownMs to 60s.
        limiter.recordResponse(429, "9999");
        assertEquals(600_000L, limiter.getRetryAfterMillis());

        limiter.reset();
        limiter.recordResponse(429, "5");
        assertEquals(60_000L, limiter.getRetryAfterMillis());
    }

    @Test
    public void exponentialBackoffDoublesOnConsecutive429sAndResetsOnSuccess() {
        AtomicLong now = new AtomicLong(1_000L);
        RateLimiter limiter = RateLimiter.cooldownOnly(10_000L, 60_000L, true, now::get);

        limiter.recordRateLimit(null);
        assertEquals(10_000L, limiter.getRetryAfterMillis());

        now.addAndGet(10_000L);
        limiter.recordRateLimit(null);
        assertEquals(20_000L, limiter.getRetryAfterMillis());

        now.addAndGet(20_000L);
        limiter.recordRateLimit(null);
        assertEquals(40_000L, limiter.getRetryAfterMillis());

        now.addAndGet(40_000L);
        limiter.recordSuccess();
        limiter.recordRateLimit(null);
        assertEquals(10_000L, limiter.getRetryAfterMillis());
    }
}
