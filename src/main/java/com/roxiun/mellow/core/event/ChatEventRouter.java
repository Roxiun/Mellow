package com.roxiun.mellow.core.event;

import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.feature.bedwars.BedwarsChatSignalParser;
import com.roxiun.mellow.feature.nicks.NumberDenicker;
import com.roxiun.mellow.feature.replay.ReplayManager;
import com.roxiun.mellow.feature.requestpopup.RequestPopupManager;
import com.roxiun.mellow.feature.stats.PregameStats;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import net.minecraft.client.Minecraft;
//? if ornithe {
import com.roxiun.mellow.platform.event.ClientChatReceivedEvent;
import org.polyfrost.oneconfig.api.event.v1.invoke.impl.Subscribe;
//?} else {
/*import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
*///?}

public final class ChatEventRouter {

    private final Minecraft mc = Minecraft.getMinecraft();
    private final MellowOneConfig config;
    private final NumberDenicker numberDenicker;
    private final PregameStats pregameStats;
    private final RequestPopupManager requestPopupManager;

    public ChatEventRouter(
        MellowOneConfig config,
        NumberDenicker numberDenicker,
        PregameStats pregameStats,
        RequestPopupManager requestPopupManager
    ) {
        this.config = config;
        this.numberDenicker = numberDenicker;
        this.pregameStats = pregameStats;
        this.requestPopupManager = requestPopupManager;
    }

    //? if ornithe {
    @Subscribe
    //?} else {
    /*@SubscribeEvent
    *///?}
    public void onChat(ClientChatReceivedEvent event) {
        if (event == null || event.message == null) {
            return;
        }
        String message = event.message.getUnformattedText();
        HypixelFeatures.getInstance().onChat(message);
        numberDenicker.onChat(event);
        pregameStats.onChat(event);
        if (requestPopupManager != null) {
            requestPopupManager.onChatMessage(message);
        }
        ReplayManager.getInstance().onChatReceived(event.message, event.type);

        if (config != null
            && config.autoWho
            && mc.thePlayer != null
            && (BedwarsChatSignalParser.isBedwarsStartMessage(message)
                || BedwarsChatSignalParser.isBedwarsRespawnMessage(message))) {
            mc.thePlayer.sendChatMessage("/who");
        }
    }
}
