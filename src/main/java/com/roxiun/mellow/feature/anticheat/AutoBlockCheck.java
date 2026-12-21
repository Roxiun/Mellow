package com.roxiun.mellow.feature.anticheat;

import com.roxiun.mellow.Mellow;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemSword;

/** Detects players swinging repeatedly while maintaining sword block state. */
public final class AutoBlockCheck extends Check {

    public AutoBlockCheck() {
        super("AutoBlock");
    }

    @Override
    public void onPlayerTick(AnticheatManager manager, ACPlayerData data) {
        if (Mellow.config == null || !Mellow.config.autoBlockCheckEnabled) {
            return;
        }
        EntityPlayer player = data.getPlayer();
        if (player == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (data.swingProgress > 0 && (data.lastSwingDetected == 0 || now - data.lastSwingDetected > 100L)) {
            boolean blockedLongEnough = data.isBlocking
                && data.lastBlockStartTime > 0
                && (now - data.lastBlockStartTime >= 150L);
            data.swingHistory.add(new ACPlayerData.SwingData(now, blockedLongEnough));
            data.lastSwingDetected = now;
            if (data.swingHistory.size() > 20) {
                data.swingHistory.remove(0);
            }
        }

        boolean holdingSword = player.getHeldItem() != null && player.getHeldItem().getItem() instanceof ItemSword;
        int unconsumedAutoBlocks = 0;

        for (int i = 0; i < data.swingHistory.size(); i++) {
            ACPlayerData.SwingData swing = data.swingHistory.get(i);
            long age = now - swing.time;
            if (swing.wasBlockingAfter == null) {
                if (age >= 150L && age <= 200L) {
                    swing.wasBlockingAfter = data.isBlocking;
                } else if (age > 200L) {
                    swing.wasBlockingAfter = Boolean.FALSE;
                }
            }
            if (holdingSword
                && age < 1000L
                && !swing.consumed
                && swing.wasBlockingBefore
                && Boolean.TRUE.equals(swing.wasBlockingAfter)) {
                unconsumedAutoBlocks++;
            }
        }

        if (unconsumedAutoBlocks >= 2) {
            // Mark counted swings consumed so a single pair doesn't fire +20 VL across 20 ticks.
            for (int i = 0; i < data.swingHistory.size(); i++) {
                ACPlayerData.SwingData swing = data.swingHistory.get(i);
                if (!swing.consumed && swing.wasBlockingBefore && Boolean.TRUE.equals(swing.wasBlockingAfter)) {
                    swing.consumed = true;
                }
            }
            String heldItemName = player.getHeldItem() == null ? "nothing" : player.getHeldItem().getDisplayName();
            manager.flag(data, this, "item: " + heldItemName + ", autoblks: " + unconsumedAutoBlocks, 1.0);
        }
    }
}
