package com.roxiun.mellow.core.event;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.feature.replay.ReplayManager;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.util.PingProviderUtils;
//? if ornithe {
import org.polyfrost.oneconfig.api.event.v1.events.TickEvent;
import org.polyfrost.oneconfig.api.event.v1.invoke.impl.Subscribe;
//?} else {
/*import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
*///?}

public class ClientTickRouter {

    private final HypixelFeatures hypixelFeatures;
    private int ticks;

    public ClientTickRouter(HypixelFeatures hypixelFeatures) {
        this.hypixelFeatures = hypixelFeatures;
    }

    //? if ornithe {
    @Subscribe
    public void onClientTick(TickEvent.Start event) {
    //?} else {
    /*@SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
    *///?}
        hypixelFeatures.onClientTick();
        GameSnapshot snapshot = hypixelFeatures.getGameSnapshot();
        if (++ticks % 20 == 0) {
            PingProviderUtils.warmTab(snapshot, Mellow.config);
        }
        if (Mellow.partyBlacklistWarningService != null) {
            Mellow.partyBlacklistWarningService.onSnapshotUpdate(snapshot);
        }
        if (Mellow.inGameTabStatsSyncService != null) {
            Mellow.inGameTabStatsSyncService.onSnapshotUpdate(snapshot);
        }
        ReplayManager.getInstance().onClientTick(snapshot);
    }
}
