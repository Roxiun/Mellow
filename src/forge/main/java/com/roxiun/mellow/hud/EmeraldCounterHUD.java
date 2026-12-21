package com.roxiun.mellow.hud;

import com.roxiun.mellow.gamestate.HypixelFeatures;

public class EmeraldCounterHUD extends BedwarsCounterHUD {

    public EmeraldCounterHUD() {
        super("§2Emeralds", 25);
    }

    @Override
    protected String getExampleText() {
        return "§2(§f2§2): §715s";
    }

    @Override
    protected String getLiveText() {
        return HypixelFeatures.getInstance().getEmeraldCounterText();
    }
}
