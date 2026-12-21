package com.roxiun.mellow.feature.replay;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
//? if ornithe {
import com.roxiun.mellow.platform.event.MouseEvent;
import com.roxiun.mellow.platform.event.RenderGameOverlayEvent;
import org.polyfrost.oneconfig.api.event.v1.invoke.impl.Subscribe;
//?} else {
/*import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
*///?}

/** Renders the replay HUD overlay and routes hotbar control clicks during playback. */
public final class ReplayEventRouter {

    private final Minecraft mc = Minecraft.getMinecraft();
    private final ReplayManager replayManager;

    public ReplayEventRouter(ReplayManager replayManager) {
        this.replayManager = replayManager;
    }

    //? if ornithe {
    @Subscribe
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
    //?} else {
    /*@SubscribeEvent
    public void onRenderOverlay(RenderGameOverlayEvent.Text event) {
    *///?}
        if (!replayManager.isPlaybackActive() || mc == null || mc.fontRendererObj == null || mc.gameSettings.hideGUI) {
            return;
        }
        List<String> lines = replayManager.getHudLines();
        if (lines.isEmpty()) {
            return;
        }
        ScaledResolution resolution = new ScaledResolution(mc);
        int y = 8;
        for (String line : lines) {
            int x = resolution.getScaledWidth() - mc.fontRendererObj.getStringWidth(line) - 8;
            mc.fontRendererObj.drawStringWithShadow(line, (float) x, (float) y, 0xFFFFFF);
            y += 10;
        }
    }

    //? if ornithe {
    @Subscribe
    //?} else {
    /*@SubscribeEvent
    *///?}
    public void onMouse(MouseEvent event) {
        if (event.dwheel != 0 || !event.buttonstate || (event.button != 0 && event.button != 1)) {
            return;
        }
        if (mc == null || mc.currentScreen != null || mc.thePlayer == null) {
            return;
        }
        if (replayManager.handlePlaybackControlClick(event.button)) {
            event.setCanceled(true);
        }
    }
}
