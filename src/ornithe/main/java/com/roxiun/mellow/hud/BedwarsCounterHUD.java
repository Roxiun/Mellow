package com.roxiun.mellow.hud;

import com.roxiun.mellow.gamestate.HypixelFeatures;
import org.polyfrost.oneconfig.api.hud.v1.HudManager;

abstract class BedwarsCounterHUD extends MellowTextHud {

    private final transient float defaultY;

    protected BedwarsCounterHUD(String id, String title, int colorArgb, float defaultY) {
        super(id, title, title + " ");
        this.defaultY = defaultY;
        setTextColor(colorArgb);
    }

    @Override
    public boolean shouldShow() {
        return HypixelFeatures.getInstance().isInBedwarsMatch();
    }

    @Override
    protected String getText() {
        HypixelFeatures features = HypixelFeatures.getInstance();
        if (HudManager.INSTANCE.isEditing() || !features.isInBedwarsMatch()) {
            return "(2): 15s";
        }
        return "(" + getSpawnCount(features) + "): " + Math.max(0, getCounterTime(features)) + "s";
    }

    @Override
    public kotlin.Pair<Float, Float> defaultPosition() {
        return new kotlin.Pair<>(5f, defaultY);
    }

    protected abstract int getSpawnCount(HypixelFeatures features);

    protected abstract int getCounterTime(HypixelFeatures features);
}
