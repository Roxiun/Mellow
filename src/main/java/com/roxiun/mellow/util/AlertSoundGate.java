package com.roxiun.mellow.util;

import net.minecraft.client.Minecraft;

/** Plays a single pling alert per lifecycle window until reset. */
public final class AlertSoundGate {

    private boolean played;

    public boolean tryPlayPling(Minecraft mc, float volume, float pitch) {
        if (mc == null || mc.thePlayer == null || played) {
            return false;
        }
        played = true;
        mc.thePlayer.playSound("note.pling", volume, pitch);
        return true;
    }

    public void reset() {
        played = false;
    }
}
