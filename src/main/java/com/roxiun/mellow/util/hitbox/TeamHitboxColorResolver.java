package com.roxiun.mellow.util.hitbox;

import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.util.MinecraftColor;
import com.roxiun.mellow.util.RgbaColor;
import java.awt.Color;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Team;

/** Resolves team-tinted hitbox/nametag colours using a cached 16-entry adjusted palette. */
public final class TeamHitboxColorResolver {

    private static final String MC_COLOR_CODES = "0123456789abcdef";
    private static volatile Palette cachedPalette;

    private TeamHitboxColorResolver() {}

    public static RgbaColor resolveTeamHitboxColor(
        Entity entity,
        MellowOneConfig config,
        int alpha
    ) {
        if (!(entity instanceof EntityPlayer) || config == null) {
            return null;
        }
        Team team = ((EntityPlayer) entity).getTeam();
        if (!(team instanceof ScorePlayerTeam)) {
            return null;
        }
        int colorIndex = extractColorIndex(((ScorePlayerTeam) team).getColorPrefix());
        if (colorIndex < 0) {
            return null;
        }
        Palette palette = getPalette(config);
        int clampedAlpha = clamp(alpha, 0, 255);
        if (clampedAlpha == 255) {
            return palette.opaque[colorIndex];
        }
        int rgb = palette.rgb[colorIndex];
        return new RgbaColor((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, clampedAlpha);
    }

    static int extractColorIndex(String input) {
        if (input == null || input.length() < 2) {
            return -1;
        }
        for (int i = 0; i < input.length() - 1; i++) {
            if (input.charAt(i) == '\u00A7') {
                char code = Character.toLowerCase(input.charAt(i + 1));
                int index = MC_COLOR_CODES.indexOf(code);
                if (index >= 0) {
                    return index;
                }
            }
        }
        return -1;
    }

    static int computeAdjustedRgb(
        int colorIndex,
        int hueMode,
        int hueOffset,
        int hueValue,
        int satMode,
        int satOffset,
        int satValue,
        int briMode,
        int briOffset,
        int briValue
    ) {
        MinecraftColor base = MinecraftColor.fromIndex(colorIndex);
        float[] hsv = Color.RGBtoHSB(base.getRed(), base.getGreen(), base.getBlue(), null);
        int hue = Math.round(hsv[0] * 360.0f);
        int saturation = Math.round(hsv[1] * 100.0f);
        int brightness = Math.round(hsv[2] * 100.0f);

        hue = hueMode == 0 ? wrapDegrees(hue + hueOffset) : clamp(hueValue, 0, 360);
        saturation = satMode == 0 ? clamp(saturation + satOffset, 0, 100) : clamp(satValue, 0, 100);
        brightness = briMode == 0 ? clamp(brightness + briOffset, 0, 100) : clamp(briValue, 0, 100);

        return Color.HSBtoRGB(hue / 360.0f, saturation / 100.0f, brightness / 100.0f) & 0xFFFFFF;
    }

    private static Palette getPalette(MellowOneConfig config) {
        Palette current = cachedPalette;
        if (current != null && current.matches(config)) {
            return current;
        }
        Palette rebuilt = new Palette(config);
        cachedPalette = rebuilt;
        return rebuilt;
    }

    private static int wrapDegrees(int value) {
        int wrapped = value % 360;
        return wrapped < 0 ? wrapped + 360 : wrapped;
    }

    private static int clamp(int value, int min, int max) {
        if (value < min) return min;
        return value > max ? max : value;
    }

    private static final class Palette {

        final int hueMode;
        final int hueOffset;
        final int hueValue;
        final int satMode;
        final int satOffset;
        final int satValue;
        final int briMode;
        final int briOffset;
        final int briValue;
        final int[] rgb = new int[16];
        final RgbaColor[] opaque = new RgbaColor[16];

        Palette(MellowOneConfig config) {
            this.hueMode = config.hitboxHueMode;
            this.hueOffset = config.hitboxHueOffset;
            this.hueValue = config.hitboxHueValue;
            this.satMode = config.hitboxSaturationMode;
            this.satOffset = config.hitboxSaturationOffset;
            this.satValue = config.hitboxSaturationValue;
            this.briMode = config.hitboxBrightnessMode;
            this.briOffset = config.hitboxBrightnessOffset;
            this.briValue = config.hitboxBrightnessValue;
            for (int i = 0; i < 16; i++) {
                int c = computeAdjustedRgb(
                    i,
                    hueMode,
                    hueOffset,
                    hueValue,
                    satMode,
                    satOffset,
                    satValue,
                    briMode,
                    briOffset,
                    briValue
                );
                rgb[i] = c;
                opaque[i] = new RgbaColor((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, 255);
            }
        }

        boolean matches(MellowOneConfig config) {
            return (
                hueMode == config.hitboxHueMode &&
                hueOffset == config.hitboxHueOffset &&
                hueValue == config.hitboxHueValue &&
                satMode == config.hitboxSaturationMode &&
                satOffset == config.hitboxSaturationOffset &&
                satValue == config.hitboxSaturationValue &&
                briMode == config.hitboxBrightnessMode &&
                briOffset == config.hitboxBrightnessOffset &&
                briValue == config.hitboxBrightnessValue
            );
        }
    }
}
