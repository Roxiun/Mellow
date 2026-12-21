package com.roxiun.mellow.util;

/** Immutable RGBA colour shared across loaders without pulling in UI or AWT types. */
public final class RgbaColor {

    private final int red;
    private final int green;
    private final int blue;
    private final int alpha;
    private final int argb;

    public RgbaColor(int red, int green, int blue, int alpha) {
        this.red = clamp(red);
        this.green = clamp(green);
        this.blue = clamp(blue);
        this.alpha = clamp(alpha);
        this.argb =
            (this.alpha << 24) |
            (this.red << 16) |
            (this.green << 8) |
            this.blue;
    }

    public int getRed() {
        return red;
    }

    public int getGreen() {
        return green;
    }

    public int getBlue() {
        return blue;
    }

    public int getAlpha() {
        return alpha;
    }

    public int getRGB() {
        return argb;
    }

    private static int clamp(int channel) {
        if (channel < 0) return 0;
        return channel > 255 ? 255 : channel;
    }
}
