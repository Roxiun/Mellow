package com.roxiun.mellow.feature.anticheat;

import static org.junit.Assert.*;

import org.junit.Test;

public class NoSlowCheckTest {

    @Test
    public void tracksPerPlayerTimersIndependently() {
        ACPlayerData playerA = new ACPlayerData(null);
        ACPlayerData playerB = new ACPlayerData(null);

        assertEquals(0L, NoSlowCheck.evaluate(playerA, true, 1000L));
        // Player B not sprinting-while-blocking must not reset Player A's timer.
        assertEquals(0L, NoSlowCheck.evaluate(playerB, false, 1100L));
        assertEquals(0L, NoSlowCheck.evaluate(playerA, true, 1150L));
        long flaggedDuration = NoSlowCheck.evaluate(playerA, true, 1250L);
        assertEquals(250L, flaggedDuration);
        // After flagging, timer resets cleanly.
        assertFalse(playerA.noSlowActive);
        assertEquals(0L, NoSlowCheck.evaluate(playerB, true, 1300L));
        assertTrue(playerB.noSlowActive);
    }

    @Test
    public void primitivePositionRingBufferReturnsSamplesInReverseChronologicalOrder() {
        ACPlayerData data = new ACPlayerData(null);
        for (int i = 1; i <= 7; i++) {
            data.recordPosition(i, i * 10.0, -i);
        }
        assertEquals(5, data.positionCount());
        assertEquals(7.0, data.posX(0), 0.001);
        assertEquals(6.0, data.posX(1), 0.001);
        assertEquals(3.0, data.posX(4), 0.001);
        assertEquals(50.0, data.posY(2), 0.001);
    }
}
