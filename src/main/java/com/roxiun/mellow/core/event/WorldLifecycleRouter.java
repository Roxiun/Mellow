package com.roxiun.mellow.core.event;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.feature.nicks.NickUtils;
import com.roxiun.mellow.feature.nicks.NumberDenicker;
import com.roxiun.mellow.feature.replay.ReplayManager;
import com.roxiun.mellow.feature.requestpopup.RequestPopupManager;
import com.roxiun.mellow.feature.stats.PregameStats;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.util.PingProviderUtils;
import net.minecraft.client.Minecraft;
//? if ornithe {
import com.roxiun.mellow.platform.event.WorldEvent;
import org.polyfrost.oneconfig.api.event.v1.invoke.impl.Subscribe;
//?} else {
/*import net.minecraftforge.event.world.WorldEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.network.FMLNetworkEvent;
*///?}

public final class WorldLifecycleRouter {

    private final NumberDenicker numberDenicker;
    private final PregameStats pregameStats;
    private final NickUtils nickUtils;
    private final RequestPopupManager requestPopupManager;

    public WorldLifecycleRouter(
        NumberDenicker numberDenicker,
        PregameStats pregameStats,
        NickUtils nickUtils,
        RequestPopupManager requestPopupManager
    ) {
        this.numberDenicker = numberDenicker;
        this.pregameStats = pregameStats;
        this.nickUtils = nickUtils;
        this.requestPopupManager = requestPopupManager;
    }

    //? if ornithe {
    @Subscribe
    //?} else {
    /*@SubscribeEvent
    *///?}
    public void onWorldLoad(WorldEvent.Load event) {
        if (event.world == null || !event.world.isRemote) {
            return;
        }
        resetMatchScopedState();
        HypixelFeatures.getInstance().onWorldChange();
    }

    //? if ornithe {
    @Subscribe
    public void onDisconnect(WorldEvent.Disconnected event) {
    //?} else {
    /*@SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
    *///?}
        Minecraft.getMinecraft().addScheduledTask(() -> {
            resetMatchScopedState();
            HypixelFeatures.getInstance().onDisconnect();
            if (requestPopupManager != null) requestPopupManager.clear();
            if (Mellow.getAnticheatManager() != null) Mellow.getAnticheatManager().clearPlayers();
            if (Mellow.playerCache != null) Mellow.playerCache.clearIdentityCache();
            PingProviderUtils.reset();
            if (Mellow.partyBlacklistWarningService != null) Mellow.partyBlacklistWarningService.reset();
        });
    }

    private void resetMatchScopedState() {
        numberDenicker.onWorldChange();
        pregameStats.onWorldChange();
        nickUtils.clearNicks();
        ReplayManager.getInstance().onWorldChange();
    }
}
