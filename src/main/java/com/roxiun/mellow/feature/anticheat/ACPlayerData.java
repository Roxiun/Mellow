package com.roxiun.mellow.feature.anticheat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemBlock;

/** Per-player movement/action tracking state for client-side anticheat checks (zero per-tick Vec3 churn). */
public final class ACPlayerData {

    private static final int POS_RING_SIZE = 5;
    private static final int CROUCH_HISTORY_SIZE = 10;

    private final EntityPlayer player;
    public final Map<String, CheckData> checkDataMap = new HashMap<>();

    // Primitive 5-slot ring buffer for ScaffoldCheck (eliminates Vec3/PositionSample allocations).
    private final double[] ringX = new double[POS_RING_SIZE];
    private final double[] ringY = new double[POS_RING_SIZE];
    private final double[] ringZ = new double[POS_RING_SIZE];
    private int ringHead;
    private int ringCount;

    public double prevPosX;
    public double prevPosZ;
    public boolean hasPrevPosition;

    public long lastBlockStartTime;
    public boolean isBlocking;
    public boolean wasBlocking;
    public boolean isCrouching;
    public boolean wasCrouching;
    public boolean wasSwinging;
    public float swingProgress;

    // NoSlow per-player state (fixes shared-check singleton race).
    public long noSlowStartTime;
    public boolean noSlowActive;

    // EagleCheck state
    public long currentTick;
    public long lastCrouchStartTick;
    public long lastCrouchEndTick;
    public long lastSwingTick;
    public int eaglePatternCount;
    public long lastEaglePatternTick;
    public int eagleConsecutiveViolations;
    public final int[] crouchDurations = new int[CROUCH_HISTORY_SIZE];
    public int crouchDurationCount;

    // ScaffoldCheck state
    public int scaffoldConsecutiveViolations;
    public String lastScaffoldViolationType;
    public long lastScaffoldViolationTime;

    // AutoBlockCheck state
    public final List<SwingData> swingHistory = new ArrayList<>();
    public long lastSwingDetected;

    public ACPlayerData(EntityPlayer player) {
        this.player = player;
    }

    public EntityPlayer getPlayer() {
        return player;
    }

    public void recordPosition(double x, double y, double z) {
        ringX[ringHead] = x;
        ringY[ringHead] = y;
        ringZ[ringHead] = z;
        ringHead = (ringHead + 1) % POS_RING_SIZE;
        if (ringCount < POS_RING_SIZE) {
            ringCount++;
        }
    }

    public int positionCount() {
        return ringCount;
    }

    /** offsetAgo = 0 is most recent sample, 1 is previous, etc. */
    public double posX(int offsetAgo) {
        return ringX[(ringHead - 1 - offsetAgo + POS_RING_SIZE * 2) % POS_RING_SIZE];
    }

    public double posY(int offsetAgo) {
        return ringY[(ringHead - 1 - offsetAgo + POS_RING_SIZE * 2) % POS_RING_SIZE];
    }

    public double posZ(int offsetAgo) {
        return ringZ[(ringHead - 1 - offsetAgo + POS_RING_SIZE * 2) % POS_RING_SIZE];
    }

    public void pushCrouchDuration(int duration) {
        int move = Math.min(crouchDurationCount, CROUCH_HISTORY_SIZE - 1);
        if (move > 0) {
            System.arraycopy(crouchDurations, 0, crouchDurations, 1, move);
        }
        crouchDurations[0] = duration;
        if (crouchDurationCount < CROUCH_HISTORY_SIZE) {
            crouchDurationCount++;
        }
    }

    public boolean isHoldingBlock() {
        return player != null && player.getHeldItem() != null && player.getHeldItem().getItem() instanceof ItemBlock;
    }

    public static final class SwingData {
        public final long time;
        public final boolean wasBlockingBefore;
        public Boolean wasBlockingAfter;
        public boolean consumed;

        public SwingData(long time, boolean wasBlockingBefore) {
            this.time = time;
            this.wasBlockingBefore = wasBlockingBefore;
        }
    }

    public static final class CheckData {
        public double violations;
        public long lastAlertTime;
    }
}
