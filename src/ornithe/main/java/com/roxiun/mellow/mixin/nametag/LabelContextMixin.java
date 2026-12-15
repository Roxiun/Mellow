package com.roxiun.mellow.mixin.nametag;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.util.nametag.NametagContextResolver;
import com.roxiun.mellow.util.nametag.NametagRenderContext;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Render.class)
public abstract class LabelContextMixin {
    // Labels can be drawn directly, outside RendererLivingEntity.renderName.
    @WrapMethod(method = "renderLivingLabel")
    private void mellow$label(Entity entity, String label, double x, double y, double z,
                              int distance, Operation<Void> original) {
        var previous = NametagRenderContext.getColor();
        try {
            NametagContextResolver.prepare(entity, Mellow.config);
            original.call(entity, label, x, y, z, distance);
        } finally {
            if (previous == null) NametagRenderContext.clear();
            else NametagRenderContext.setColor(previous);
        }
    }
}
