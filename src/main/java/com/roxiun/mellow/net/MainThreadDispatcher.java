package com.roxiun.mellow.net;

import net.minecraft.client.Minecraft;

public final class MainThreadDispatcher {

    private MainThreadDispatcher() {}

    public static void run(Runnable task) {
        if (task == null) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        mc.addScheduledTask(task);
    }
}
