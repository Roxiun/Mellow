package com.roxiun.mellow.util.hitbox;

import com.roxiun.mellow.util.MinecraftColor;
import com.roxiun.mellow.util.RgbaColor;
import org.junit.Test;
import static org.junit.Assert.*;

public class TeamHitboxColorResolverTest {

    @Test
    public void extractsValidMinecraftColorIndices() {
        assertEquals(12, TeamHitboxColorResolver.extractColorIndex("§c§lR "));
        assertEquals(9, TeamHitboxColorResolver.extractColorIndex("§l§9B "));
        assertEquals(10, TeamHitboxColorResolver.extractColorIndex("§A"));
        assertEquals(-1, TeamHitboxColorResolver.extractColorIndex("§l§rNoColor"));
        assertEquals(-1, TeamHitboxColorResolver.extractColorIndex(null));
        assertEquals(-1, TeamHitboxColorResolver.extractColorIndex(""));
    }

    @Test
    public void computesIdentityWrapAndStaticHsbAdjustments() {
        // Identity offsets preserve base Minecraft red (0xFF5555 -> hue 0, sat 67%, bri 100%).
        MinecraftColor red = MinecraftColor.fromIndex(12);
        int identity = TeamHitboxColorResolver.computeAdjustedRgb(12, 0, 0, 0, 0, 0, 100, 0, 0, 100);
        assertEquals(red.getRed(), (identity >> 16) & 0xFF);
        assertEquals(red.getGreen(), (identity >> 8) & 0xFF, 2);
        assertEquals(red.getBlue(), identity & 0xFF, 2);

        // Hue wrapping: -120 deg from red (0 deg) == +240 deg (pure blue when sat=100, bri=100).
        int wrappedNeg = TeamHitboxColorResolver.computeAdjustedRgb(12, 0, -120, 0, 1, 0, 100, 1, 0, 100);
        int wrappedPos = TeamHitboxColorResolver.computeAdjustedRgb(12, 0, 240, 0, 1, 0, 100, 1, 0, 100);
        assertEquals(wrappedPos, wrappedNeg);
        assertEquals(0x0000FF, wrappedNeg);

        // Static brightness=0 yields pure black regardless of base color.
        assertEquals(0x000000, TeamHitboxColorResolver.computeAdjustedRgb(12, 1, 0, 120, 1, 0, 100, 1, 0, 0));
    }

    @Test
    public void rgbaColorClampsChannelsAndPacksArgb() {
        RgbaColor clamped = new RgbaColor(-5, 300, 128, 999);
        assertEquals(0, clamped.getRed());
        assertEquals(255, clamped.getGreen());
        assertEquals(128, clamped.getBlue());
        assertEquals(255, clamped.getAlpha());
        assertEquals(0xFF00FF80, clamped.getRGB());
    }
}
