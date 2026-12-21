package com.roxiun.mellow.hud;

import com.roxiun.mellow.gamestate.HypixelFeatures;

public class DiamondCounterHUD extends BedwarsCounterHUD {

    public DiamondCounterHUD() {
        super("mellow_diamondcounterhud", "Diamonds", 0xff55ffff, 45f);
    }

    @Override
    protected int getSpawnCount(HypixelFeatures features) {
        return features.getDiamondSpawnCount();
    }

    @Override
    protected int getCounterTime(HypixelFeatures features) {
        return features.getDiamondCounterTime();
    }
}
