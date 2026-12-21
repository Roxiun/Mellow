package com.roxiun.mellow.mixin;

import com.mojang.authlib.GameProfile;
import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.util.PingProviderUtils;
import com.roxiun.mellow.util.PlayerUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.util.UUID;
import net.minecraft.client.network.NetworkPlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(NetworkPlayerInfo.class)
public class PingMixin {

    @Shadow
    private int responseTime;

    @Inject(method = "getResponseTime", at = @At("HEAD"), cancellable = true)
    private void onGetResponseTime(CallbackInfoReturnable<Integer> cir) {
        MellowOneConfig config = Mellow.config;
        if (config == null) {
            return;
        }
        // Only substitute external ping when vanilla has no valid measurement.
        int original = this.responseTime;
        if (original > 1 && original < 999) {
            return;
        }

        boolean useAurora = PingProviderUtils.shouldUseAurora(config);
        boolean useLuna = !useAurora && PingProviderUtils.shouldUseLuna(config);
        if (!useAurora && !useLuna) {
            return;
        }
        if (!PingProviderUtils.canUseExternalPing(HypixelFeatures.getInstance().getGameSnapshot())) {
            return;
        }

        NetworkPlayerInfo info = (NetworkPlayerInfo) (Object) this;
        GameProfile profile = info.getGameProfile();
        UUID uuid = profile == null ? null : profile.getId();
        if (uuid == null || PlayerUtils.isObfuscatedTabEntry(info)) {
            return;
        }
        if (Mellow.nickUtils != null && Mellow.nickUtils.isNicked(profile.getName())) {
            return;
        }

        int cached;
        if (useAurora) {
            if (Mellow.auroraPingService == null) return;
            cached = Mellow.auroraPingService.getCachedPing(UUIDUtils.toCompact(uuid));
        } else {
            if (Mellow.lunaPingService == null || !PingProviderUtils.hasLunaApiKey(config)) return;
            cached = Mellow.lunaPingService.getCachedPing(uuid.toString());
        }
        if (cached >= 0) {
            cir.setReturnValue(cached);
        }
    }
}
