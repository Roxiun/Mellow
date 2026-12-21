package com.roxiun.mellow.mixin.compat.polynametag;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.util.RgbaColor;
import com.roxiun.mellow.util.nametag.NametagRenderContext;
//? if ornithe {
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
//?} else {
/*import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;
*///?}

@Pseudo
//? if ornithe {
@Mixin(targets = "org.polyfrost.polynametag.client.NametagRenderer", remap = false)
public abstract class PolyNametagRenderingMixin {
    // A static ModifyReturnValue handler supports both the static 1.2 method and the instance method in 1.3+.
    @ModifyReturnValue(method = {"backgroundColor(I)I", "backgroundArgb()I"}, at = @At("RETURN"), require = 1)
    private static int mellow$background(int original) {
        MellowOneConfig config = Mellow.config;
        if (config == null || !config.coloredNametagBackgrounds || !config.coloredNametagAffectPolyNametag) {
            return original;
        }
        RgbaColor color = NametagRenderContext.getColor();
        return color == null ? original : (original & 0xFF000000) | (color.getRGB() & 0xFFFFFF);
    }
//?} else {
/*@Mixin(targets = "org.polyfrost.polynametag.render.NametagRenderingKt", remap = false)
public class PolyNametagRenderingMixin {

    @Dynamic
    @ModifyArgs(
        method = "drawBackground",
        at = @At(
            value = "INVOKE",
            target = "Lorg/lwjgl/opengl/GL11;glColor4f(FFFF)V"
        ),
        remap = false,
        require = 0
    )
    private static void mellow$setBackgroundColor(Args args) {
        MellowOneConfig config = Mellow.config;
        if (config == null || !config.coloredNametagBackgrounds || !config.coloredNametagAffectPolyNametag) {
            return;
        }
        RgbaColor color = NametagRenderContext.getColor();
        if (color == null) return;
        args.set(0, color.getRed() / 255f);
        args.set(1, color.getGreen() / 255f);
        args.set(2, color.getBlue() / 255f);
    }
*///?}
}
