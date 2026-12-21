package com.roxiun.mellow.mixin.platform;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.platform.event.TickEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import org.polyfrost.oneconfig.api.event.v1.EventManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityPlayer.class)
public abstract class PlayerTickMixin {

    @Inject(method = "onUpdate", at = @At("HEAD"))
    private void mellow$start(CallbackInfo ci) {
        if (Mellow.config == null || !Mellow.config.anticheatEnabled) {
            return;
        }
        EntityPlayer player = (EntityPlayer) (Object) this;
        if (player.worldObj != null && player.worldObj.isRemote && player != Minecraft.getMinecraft().thePlayer) {
            EventManager.INSTANCE.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.START, player));
        }
    }
}
