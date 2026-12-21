package com.roxiun.mellow.util;

import com.mojang.authlib.GameProfile;
import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.gamestate.GameSnapshot;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;

public final class PingProviderUtils {

    public static final int PROVIDER_NONE = 0;
    public static final int PROVIDER_AURORA = 1;
    public static final int PROVIDER_LUNA = 2;

    private static long lastSession = -1L;
    private static int lastProvider = -1;
    private static String lastLunaKey = "";

    private PingProviderUtils() {}

    public static void reset() {
        if (Mellow.auroraPingService != null) {
            Mellow.auroraPingService.clearCache();
        }
        if (Mellow.lunaPingService != null) {
            Mellow.lunaPingService.clearCache();
        }
        lastSession = -1L;
    }

    public static boolean shouldUseAurora(MellowOneConfig config) {
        return config != null && config.pingProvider == PROVIDER_AURORA;
    }

    public static boolean shouldUseLuna(MellowOneConfig config) {
        return config != null && config.pingProvider == PROVIDER_LUNA;
    }

    public static boolean hasLunaApiKey(MellowOneConfig config) {
        return config != null && config.lunaPingApiKey != null && !config.lunaPingApiKey.trim().isEmpty();
    }

    public static boolean canUseExternalPing(GameSnapshot snapshot) {
        return snapshot != null && snapshot.isOnHypixel() && !snapshot.isLobby();
    }

    /** Called once per second on the client thread; render hooks only read cached values. */
    public static void warmTab(GameSnapshot snapshot, MellowOneConfig config) {
        if (snapshot == null || config == null) {
            return;
        }
        String lunaKey = config.lunaPingApiKey == null ? "" : config.lunaPingApiKey;
        if (lastSession != snapshot.getSessionId()
            || lastProvider != config.pingProvider
            || !Objects.equals(lastLunaKey, lunaKey)) {
            reset();
            lastSession = snapshot.getSessionId();
            lastProvider = config.pingProvider;
            lastLunaKey = lunaKey;
        }
        if (config.pingProvider == PROVIDER_NONE || !canUseExternalPing(snapshot)) {
            return;
        }
        boolean useAurora = shouldUseAurora(config) && Mellow.auroraPingService != null;
        boolean useLuna = shouldUseLuna(config) && hasLunaApiKey(config) && Mellow.lunaPingService != null;
        if (!useAurora && !useLuna) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        NetHandlerPlayClient netHandler = mc == null ? null : mc.getNetHandler();
        if (netHandler == null || netHandler.getPlayerInfoMap() == null) {
            return;
        }
        for (NetworkPlayerInfo info : netHandler.getPlayerInfoMap()) {
            if (info == null) {
                continue;
            }
            GameProfile profile = info.getGameProfile();
            if (profile == null || profile.getId() == null || profile.getId().version() != 4) {
                continue;
            }
            int ping = info.getResponseTime();
            if (ping > 1 && ping < 999) {
                continue;
            }
            if (PlayerUtils.isObfuscatedTabEntry(info)) {
                continue;
            }
            if (Mellow.nickUtils != null && Mellow.nickUtils.isNicked(profile.getName())) {
                continue;
            }
            if (useAurora) {
                Mellow.auroraPingService.fetchAsync(UUIDUtils.toCompact(profile.getId()), null);
            } else {
                Mellow.lunaPingService.fetchAsync(profile.getId().toString(), lunaKey);
            }
        }
    }
}
