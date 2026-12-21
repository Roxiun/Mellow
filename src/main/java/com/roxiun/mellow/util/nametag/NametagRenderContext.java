package com.roxiun.mellow.util.nametag;

import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.util.RgbaColor;
import com.roxiun.mellow.util.hitbox.TeamHitboxColorResolver;
import net.minecraft.entity.Entity;

/** Thread-local active nametag background colour for vanilla and PolyNametag render passes. */
public final class NametagRenderContext {

    private static final ThreadLocal<RgbaColor> COLOR = new ThreadLocal<>();

    private NametagRenderContext() {}

    public static void prepare(Entity entity, MellowOneConfig config) {
        if (config == null || !config.coloredNametagBackgrounds) {
            COLOR.remove();
            return;
        }
        RgbaColor resolved = TeamHitboxColorResolver.resolveTeamHitboxColor(entity, config, 255);
        if (resolved == null) {
            COLOR.remove();
        } else {
            COLOR.set(resolved);
        }
    }

    public static void setColor(RgbaColor color) {
        if (color == null) {
            COLOR.remove();
        } else {
            COLOR.set(color);
        }
    }

    public static RgbaColor getColor() {
        return COLOR.get();
    }

    public static void clear() {
        COLOR.remove();
    }
}
