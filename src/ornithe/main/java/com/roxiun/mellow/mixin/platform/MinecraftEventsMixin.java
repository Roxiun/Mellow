package com.roxiun.mellow.mixin.platform;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.roxiun.mellow.platform.event.MouseEvent;
import com.roxiun.mellow.platform.event.WorldEvent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import org.lwjgl.input.Mouse;
import org.polyfrost.oneconfig.api.event.v1.EventManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MinecraftEventsMixin {

    @Shadow public WorldClient theWorld;

    // Wrapped rather than redirected so it chains with other mods that also hook this Mouse.next() call.
    @WrapOperation(method = "runTick", at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;next()Z"))
    private boolean mellow$mouse(Operation<Boolean> original) {
        while (original.call()) {
            int wheel = Mouse.getEventDWheel();
            int button = Mouse.getEventButton();
            if (wheel == 0 && button == -1) {
                return true;
            }
            MouseEvent event = new MouseEvent(wheel, button, Mouse.getEventButtonState());
            EventManager.INSTANCE.post(event);
            if (!event.isCanceled()) return true;
        }
        return false;
    }

    @Inject(method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V", at = @At("HEAD"))
    private void mellow$unload(WorldClient world, String message, CallbackInfo ci) {
        if (theWorld != null) {
            EventManager.INSTANCE.post(new WorldEvent.Unload(theWorld));
        }
    }

    @Inject(method = "loadWorld(Lnet/minecraft/client/multiplayer/WorldClient;Ljava/lang/String;)V", at = @At("RETURN"))
    private void mellow$load(WorldClient world, String message, CallbackInfo ci) {
        if (world != null) {
            EventManager.INSTANCE.post(new WorldEvent.Load(world));
        } else {
            EventManager.INSTANCE.post(new WorldEvent.Disconnected());
        }
    }
}
