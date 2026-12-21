package com.roxiun.mellow.mixin.platform;

import com.roxiun.mellow.platform.event.EntityJoinWorldEvent;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;
import org.polyfrost.oneconfig.api.event.v1.EventManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldClient.class)
public abstract class WorldEntityMixin {

    @Inject(method = "spawnEntityInWorld", at = @At("RETURN"))
    private void mellow$join(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() && entity instanceof EntityPlayer) {
            EventManager.INSTANCE.post(new EntityJoinWorldEvent(entity, (World) (Object) this));
        }
    }
}
