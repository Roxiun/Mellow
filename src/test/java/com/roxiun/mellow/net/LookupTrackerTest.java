package com.roxiun.mellow.net;

import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;
import static org.junit.Assert.*;

public class LookupTrackerTest {

    @Test
    public void successIsRetainedRegardlessOfElapsedTimeAndNewPlayersStillResolve() {
        AtomicLong clock = new AtomicLong();
        LookupTracker<String> tracker = new LookupTracker<>(clock::get);
        LookupTracker.Attempt first = tracker.begin("alex");
        assertNull(tracker.begin("alex"));
        tracker.finish("alex", first, true);
        clock.set(3_600_000L);
        assertNull(tracker.begin("alex"));
        assertNotNull(tracker.begin("sam"));
    }

    @Test
    public void failuresGetOnlyOneDelayedRetryAndRespectCooldown() {
        AtomicLong clock = new AtomicLong();
        LookupTracker<String> tracker = new LookupTracker<>(clock::get);
        tracker.finish("alex", tracker.begin("alex"), false, 60_000L);
        clock.set(30_000L);
        assertNull(tracker.begin("alex"));
        clock.set(60_000L);
        LookupTracker.Attempt retry = tracker.begin("alex");
        assertNotNull(retry);
        tracker.finish("alex", retry, false);
        clock.set(3_600_000L);
        assertNull(tracker.begin("alex"));
        assertTrue(tracker.finished("alex"));
    }

    @Test
    public void invalidatingOnePlayerRejectsStaleCompletionWithoutAffectingOthers() {
        LookupTracker<String> tracker = new LookupTracker<>();
        LookupTracker.Attempt alex = tracker.begin("alex");
        LookupTracker.Attempt sam = tracker.begin("sam");
        tracker.remove("alex");
        assertFalse(tracker.finish("alex", alex, true));
        assertTrue(tracker.finish("sam", sam, true));
        assertNotNull(tracker.begin("alex"));
        assertNull(tracker.begin("sam"));
        tracker.clear();
        assertNotNull(tracker.begin("sam"));
    }
}
