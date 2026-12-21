package com.roxiun.mellow.platform.event;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import org.polyfrost.oneconfig.api.event.v1.events.Event;

public class RenderGameOverlayEvent implements Event {

    public enum ElementType { ALL }

    public final ElementType type;
    public final float partialTicks;
    public final ScaledResolution resolution;

    protected RenderGameOverlayEvent(ElementType type, float partialTicks) {
        this.type = type;
        this.partialTicks = partialTicks;
        this.resolution = new ScaledResolution(Minecraft.getMinecraft());
    }

    public static final class Post extends RenderGameOverlayEvent {
        public Post(ElementType type, float partialTicks) {
            super(type, partialTicks);
        }
    }
}
