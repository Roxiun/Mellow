package com.roxiun.mellow.util.nametag;

import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.util.hitbox.TeamHitboxColorResolver;
import net.minecraft.entity.Entity;

public final class NametagContextResolver {
    private NametagContextResolver() {}

    public static void prepare(Entity entity, MellowOneConfig config) {
        if (config == null || !config.coloredNametagBackgrounds) {
            NametagRenderContext.clear();
            return;
        }
        NametagRenderContext.setColor(TeamHitboxColorResolver.resolveTeamHitboxColor(entity, config, 255));
    }
}
