package com.roxiun.mellow.core.event;

import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.util.nametag.NametagRenderContext;
import net.minecraft.entity.EntityLivingBase;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;

public class NametagColorRouter {

    private final MellowOneConfig config;

    public NametagColorRouter(MellowOneConfig config) {
        this.config = config;
    }

    @SubscribeEvent
    public void onPreRenderNametag(RenderLivingEvent.Specials.Pre<EntityLivingBase> event) {
        NametagRenderContext.prepare(event.entity, config);
    }

    @SubscribeEvent
    public void onPostRenderNametag(RenderLivingEvent.Specials.Post<EntityLivingBase> event) {
        NametagRenderContext.clear();
    }
}
