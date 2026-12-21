package com.roxiun.mellow.hud;

import cc.polyfrost.oneconfig.config.core.OneColor;
import cc.polyfrost.oneconfig.hud.SingleTextHud;
import com.roxiun.mellow.gamestate.HypixelFeatures;

abstract class BedwarsCounterHUD extends SingleTextHud {

    protected BedwarsCounterHUD(String title, int y) {
        super(
            title,
            false,
            5,
            y,
            1,
            false,
            false,
            0,
            0,
            0,
            new OneColor(0, 0, 0, 0),
            false,
            0,
            new OneColor(0, 0, 0, 0)
        );
        this.textType = 1;
    }

    @Override
    public boolean shouldShow() {
        return super.shouldShow() && HypixelFeatures.getInstance().isInBedwarsMatch();
    }

    @Override
    protected String getText(boolean example) {
        return example ? getExampleText() : getLiveText();
    }

    protected abstract String getExampleText();

    protected abstract String getLiveText();
}
