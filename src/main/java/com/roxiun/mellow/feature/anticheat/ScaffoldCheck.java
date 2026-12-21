package com.roxiun.mellow.feature.anticheat;

import com.roxiun.mellow.Mellow;
import net.minecraft.entity.player.EntityPlayer;

/** Detects high-speed backwards bridging and towering (scaffold) patterns. */
public final class ScaffoldCheck extends Check {

    public ScaffoldCheck() {
        super("Scaffold");
    }

    @Override
    public void onPlayerTick(AnticheatManager manager, ACPlayerData data) {
        if (Mellow.config == null || !Mellow.config.scaffoldCheckEnabled) {
            return;
        }
        EntityPlayer player = data.getPlayer();
        if (player == null || player.isRiding() || data.positionCount() < 5) {
            return;
        }

        long tick = data.currentTick;
        double pitch = player.rotationPitch;
        double dxTick = data.posX(0) - data.posX(1);
        double dzTick = data.posZ(0) - data.posZ(1);
        double dx = dxTick * 20.0;
        double dz = dzTick * 20.0;
        double speedXZSq = dx * dx + dz * dz;
        double speedY = (data.posY(1) - data.posY(2)) * 20.0;
        double avgAccelY = 50.0 * ((data.posY(1) - data.posY(2)) - (data.posY(3) - data.posY(4)));
        double angleDiff = relativeMoveAngle(dxTick, dzTick, player.rotationYaw);

        boolean flagged = false;
        if (player.isSwingInProgress
            && player.hurtTime == 0
            && pitch > 50.0
            && speedXZSq > 9.0
            && speedXZSq < 100.0
            && data.isHoldingBlock()
            && Math.abs(angleDiff) > 165.0
            && Math.abs(avgAccelY) >= 0.001) {
            double speedXZ = Math.sqrt(speedXZSq);
            double pitchFactor = clamp01((pitch - 50.0) / 40.0);
            double angleFactor = clamp01((Math.abs(angleDiff) - 165.0) / 15.0);

            String checkType = "";
            double baseVL = 0.0;
            if (speedY >= 4.0 && speedY <= 15.0 && avgAccelY > -25.0) {
                checkType = "tower";
                double severity = pitchFactor * 0.3
                    + angleFactor * 0.3
                    + clamp01((speedY - 4.0) / 11.0) * 0.3
                    + clamp01((avgAccelY + 25.0) / 25.0) * 0.1;
                baseVL = 3.0 + severity * 3.0;
            } else if (speedY >= -1.0 && speedY <= 4.0 && Math.abs(speedY) > 0.005 && speedXZSq > 25.0) {
                checkType = "horizontal";
                double severity = pitchFactor * 0.3
                    + angleFactor * 0.3
                    + clamp01((speedXZ - 5.0) / 5.0) * 0.4;
                baseVL = 3.0 + severity * 3.0;
            }

            if (!checkType.isEmpty()) {
                int consecutive = checkType.equals(data.lastScaffoldViolationType)
                    && (tick - data.lastScaffoldViolationTime) < 40
                    ? data.scaffoldConsecutiveViolations + 1
                    : 0;
                data.scaffoldConsecutiveViolations = consecutive;
                data.lastScaffoldViolationType = checkType;
                data.lastScaffoldViolationTime = tick;

                double finalVL = baseVL * (1.0 + Math.min(consecutive, 5) * 0.2);
                manager.flag(
                    data,
                    this,
                    String.format("type: %s, angle: %.1f, speed: %.2f, accelY: %.2f",
                        checkType, angleDiff, speedXZ, avgAccelY),
                    finalVL
                );
                flagged = true;
            }
        }

        if (!flagged && tick - data.lastScaffoldViolationTime > 60) {
            data.scaffoldConsecutiveViolations = 0;
        }
    }

    private static double clamp01(double value) {
        return Math.max(0.0, Math.min(1.0, value));
    }
}
