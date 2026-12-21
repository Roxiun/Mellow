package com.roxiun.mellow.hud;

import com.roxiun.mellow.gamestate.HypixelFeatures;

public class DiamondCounterHUD extends BedwarsCounterHUD {

    public DiamondCounterHUD() {
        super("§bDiamonds", 45);
    }

    @Override
    protected String getExampleText() {
        return "§b(§f2§b): §715s";
    }

    @Override
    protected String getLiveText() {
        return HypixelFeatures.getInstance().getDiamondCounterText();
    }
}
