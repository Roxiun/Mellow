package com.roxiun.mellow.hud;

import com.roxiun.mellow.gamestate.HypixelFeatures;

public class EmeraldCounterHUD extends BedwarsCounterHUD {

    public EmeraldCounterHUD() {
        super("mellow_emeraldcounterhud", "Emeralds", 0xff00aa00, 25f);
    }

    @Override
    protected int getSpawnCount(HypixelFeatures features) {
        return features.getEmeraldSpawnCount();
    }

    @Override
    protected int getCounterTime(HypixelFeatures features) {
        return features.getEmeraldCounterTime();
    }
}
