package com.roxiun.mellow.feature.anticheat;

import net.minecraft.util.MathHelper;

/** Base class for client-side anticheat checks. */
public abstract class Check {

    private final String name;

    protected Check(String name) {
        this.name = name;
    }

    public String getName() {
        return name;
    }

    public abstract void onPlayerTick(AnticheatManager manager, ACPlayerData data);

    /** Signed angle in [-180, 180] between horizontal movement (dx, dz) and player yaw. */
    protected static double relativeMoveAngle(double dx, double dz, float yaw) {
        double moveAngle = Math.toDegrees(Math.atan2(-dx, dz));
        return MathHelper.wrapAngleTo180_double(moveAngle - yaw);
    }
}
