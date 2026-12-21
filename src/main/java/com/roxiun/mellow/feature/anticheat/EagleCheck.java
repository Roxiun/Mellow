package com.roxiun.mellow.feature.anticheat;

import com.roxiun.mellow.Mellow;
import net.minecraft.entity.player.EntityPlayer;

/** Detects mechanical fast-bridging (eagle) sneak/swing patterns. */
public final class EagleCheck extends Check {

    public EagleCheck() {
        super("Eagle");
    }

    @Override
    public void onPlayerTick(AnticheatManager manager, ACPlayerData data) {
        if (Mellow.config == null || !Mellow.config.eagleCheckEnabled) {
            return;
        }
        EntityPlayer player = data.getPlayer();
        if (player == null || !data.hasPrevPosition) {
            return;
        }

        long tick = data.currentTick;
        double moveYaw = relativeMoveAngle(player.posX - data.prevPosX, player.posZ - data.prevPosZ, player.rotationYaw);
        long crouchDuration = data.lastCrouchEndTick - data.lastCrouchStartTick;

        boolean lookingDown = player.rotationPitch >= 70f;
        boolean extremelyDown = player.rotationPitch >= 85f;
        boolean movingBackwards = Math.abs(moveYaw) >= 90f;
        boolean directlyBackwards = Math.abs(moveYaw) >= 160f;
        boolean flagged = false;

        if (lookingDown && data.isHoldingBlock()) {
            boolean quickCrouch = crouchDuration >= 1 && crouchDuration <= 2;
            boolean swingOnCrouch = data.lastSwingTick >= data.lastCrouchEndTick
                && data.lastSwingTick <= data.lastCrouchEndTick + 1;

            if (quickCrouch && swingOnCrouch) {
                boolean consistent = false;
                double consistencyScore = 0.0;
                if (data.crouchDurationCount >= 3) {
                    int d0 = data.crouchDurations[0];
                    int d1 = data.crouchDurations[1];
                    int d2 = data.crouchDurations[2];
                    consistent = d0 <= 2 && d1 <= 2 && d2 <= 2;
                    double mean = (d0 + d1 + d2) / 3.0;
                    double variance = ((d0 - mean) * (d0 - mean) + (d1 - mean) * (d1 - mean) + (d2 - mean) * (d2 - mean)) / 3.0;
                    consistencyScore = Math.max(0.0, Math.min(1.0, 1.0 - (variance / 4.0)));
                }

                if (tick - data.lastEaglePatternTick > 15) {
                    data.eaglePatternCount = 0;
                }
                data.eaglePatternCount++;
                data.lastEaglePatternTick = tick;

                if (data.eaglePatternCount >= 2) {
                    data.eagleConsecutiveViolations++;
                    double finalVL = 2.0
                        * (extremelyDown ? 1.5 : 1.0)
                        * (data.lastSwingTick == data.lastCrouchEndTick ? 1.4 : 1.0)
                        * (directlyBackwards ? 1.8 : (movingBackwards ? 1.5 : 1.0))
                        * (1.0 + consistencyScore * 0.5)
                        * (1.0 + Math.min(data.eagleConsecutiveViolations, 5) * 0.15);

                    String checkType = movingBackwards
                        ? "backwards-bridging"
                        : (consistent ? "consistent-pattern" : "mechanical-pattern");
                    manager.flag(
                        data,
                        this,
                        String.format("type: %s, angle: %.1f, crouch: %dt, consistency: %.2f",
                            checkType, moveYaw, crouchDuration, consistencyScore),
                        finalVL
                    );
                    flagged = true;
                    data.eaglePatternCount = 0;
                }
            } else if (data.lastSwingTick == tick
                && data.lastCrouchEndTick >= tick - 1
                && data.lastCrouchStartTick == data.lastCrouchEndTick - 1) {
                data.eagleConsecutiveViolations++;
                double vlAmount = 3.5
                    * (extremelyDown ? 1.6 : (player.rotationPitch >= 80f ? 1.3 : 1.0))
                    * (directlyBackwards ? 1.5 : (movingBackwards ? 1.2 : 1.0))
                    * (1.0 + Math.min(data.eagleConsecutiveViolations, 5) * 0.15);
                manager.flag(
                    data,
                    this,
                    String.format("type: instant-sequence, angle: %.1f, pitch: %.1f", moveYaw, player.rotationPitch),
                    vlAmount
                );
                flagged = true;
                data.eaglePatternCount = 0;
            }
        }

        if (!flagged) {
            if (tick - data.lastEaglePatternTick > 15) {
                data.eaglePatternCount = 0;
            }
            if (data.eagleConsecutiveViolations > 0) {
                data.eagleConsecutiveViolations--;
            }
        }
    }
}
