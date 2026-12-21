package com.roxiun.mellow.feature.anticheat;

import com.roxiun.mellow.Mellow;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemBow;
import net.minecraft.item.ItemFood;
import net.minecraft.item.ItemSword;

/** Detects players sprinting while using a slowdown item (sword block, food, bow). */
public final class NoSlowCheck extends Check {

    static final long THRESHOLD_MS = 200L;

    public NoSlowCheck() {
        super("NoSlow");
    }

    @Override
    public void onPlayerTick(AnticheatManager manager, ACPlayerData data) {
        if (Mellow.config == null || !Mellow.config.noSlowCheckEnabled) {
            return;
        }
        EntityPlayer player = data.getPlayer();
        if (player == null) {
            return;
        }
        boolean active = isUsingSlowdownItem(player) && player.isSprinting() && !player.isRiding();
        long duration = evaluate(data, active, System.currentTimeMillis());
        if (duration > THRESHOLD_MS) {
            manager.flag(data, this, "duration: " + duration + "ms", 1.0);
        }
    }

    /** Stateful per-player evaluation; returns offending duration > THRESHOLD_MS when triggered, else 0. */
    static long evaluate(ACPlayerData data, boolean currentlyNoSlow, long nowMs) {
        if (currentlyNoSlow && !data.noSlowActive) {
            data.noSlowStartTime = nowMs;
            data.noSlowActive = true;
            return 0L;
        }
        if (!currentlyNoSlow) {
            data.noSlowActive = false;
            data.noSlowStartTime = 0L;
            return 0L;
        }
        long duration = nowMs - data.noSlowStartTime;
        if (duration > THRESHOLD_MS) {
            data.noSlowActive = false;
            data.noSlowStartTime = 0L;
            return duration;
        }
        return 0L;
    }

    private static boolean isUsingSlowdownItem(EntityPlayer player) {
        if (player.getHeldItem() == null) {
            return false;
        }
        Item item = player.getHeldItem().getItem();
        if (player.isBlocking() && item instanceof ItemSword) {
            return true;
        }
        return player.isUsingItem() && (item instanceof ItemFood || item instanceof ItemBow);
    }
}
