package com.roxiun.mellow.core.event;

import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.feature.stats.tab.ExtendedStatsTabOverlay;
import com.roxiun.mellow.feature.stats.tab.ExtendedTabStatsMode;
import com.roxiun.mellow.feature.stats.tab.VanillaHudTabIntegration;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.stats.StatScope;
import net.minecraft.client.Minecraft;
//? if ornithe {
import com.roxiun.mellow.platform.event.MouseEvent;
import org.polyfrost.oneconfig.api.event.v1.events.TickEvent;
import org.polyfrost.oneconfig.api.event.v1.invoke.impl.Subscribe;
//?} else {
/*import net.minecraftforge.client.event.MouseEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
*///?}

/** Coordinates extended tab overlay lifecycle, double-tap pin state, and mouse-wheel scrolling. */
public final class TabOverlayRouter {

    private static final long DOUBLE_TAP_WINDOW_MS = 300L;
    private static final long MAX_TAP_HOLD_MS = 180L;
    private static final long NO_TIME = Long.MIN_VALUE;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final MellowOneConfig config;
    private ExtendedStatsTabOverlay overlay;

    private boolean wasActiveLastFrame;
    private StatScope lastScope;
    private long lastSessionId = Long.MIN_VALUE;
    private int lastDimensionId = Integer.MIN_VALUE;
    private boolean tabWasDown;
    private long tabPressStartedAtMs = NO_TIME;
    private long pendingTapReleaseAtMs = NO_TIME;
    private boolean pinnedByDoubleTap;

    public TabOverlayRouter(MellowOneConfig config) {
        this.config = config;
    }

    /** Called from the real player-list pass, including VanillaHUD animation frames. */
    public ExtendedStatsTabOverlay prepareOverlay() {
        StatScope scope = ExtendedTabStatsMode.resolveScope();
        if (!isExtendedModeActive(scope)) return null;
        ExtendedStatsTabOverlay result = getOverlay();
        if (result != null && shouldResetScroll(scope)) result.resetScroll();
        return result;
    }

    public boolean isPinned() {
        return pinnedByDoubleTap && isExtendedModeActive() && config.extendedTabStatsDoubleTapPin;
    }

    //? if ornithe {
    @Subscribe
    public void onClientTick(TickEvent.End event) {
    //?} else {
    /*@SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
    *///?}
        boolean tabDown = isTabKeyDown();
        StatScope scope = ExtendedTabStatsMode.resolveScope();
        if (!isExtendedModeActive(scope)) {
            clearDoubleTapState();
            resetIfNeeded();
            tabWasDown = tabDown;
            return;
        }
        if (VanillaHudTabIntegration.usesToggle()) {
            clearDoubleTapState();
            tabWasDown = tabDown;
            return;
        }
        if (!tabDown && !pinnedByDoubleTap && !VanillaHudTabIntegration.isRendering()) {
            resetIfNeeded();
        }

        long now = System.currentTimeMillis();
        if (pendingTapReleaseAtMs != NO_TIME && now - pendingTapReleaseAtMs > DOUBLE_TAP_WINDOW_MS) {
            pendingTapReleaseAtMs = NO_TIME;
        }
        if (!tabWasDown && tabDown) {
            tabPressStartedAtMs = now;
            if (pinnedByDoubleTap) {
                pinnedByDoubleTap = false;
                pendingTapReleaseAtMs = NO_TIME;
            }
        } else if (tabWasDown && !tabDown) {
            onTabReleased(now);
        }
        tabWasDown = tabDown;
    }

    //? if ornithe {
    @Subscribe
    //?} else {
    /*@SubscribeEvent
    *///?}
    public void onMouse(MouseEvent event) {
        if (event.dwheel == 0 || mc == null || mc.currentScreen != null || mc.gameSettings == null) {
            return;
        }
        if (!isTabOverlayInputActive() || mc.getNetHandler() == null || mc.getNetHandler().getPlayerInfoMap() == null) {
            return;
        }
        ExtendedStatsTabOverlay current = getOverlay();
        if (current != null && current.handleMouseWheel(event.dwheel)) {
            event.setCanceled(true);
        }
    }

    public boolean isExtendedModeActive() {
        return isExtendedModeActive(ExtendedTabStatsMode.resolveScope());
    }

    public boolean isTabOverlayInputActive() {
        return isExtendedModeActive() && (isTabKeyDown() || pinnedByDoubleTap || VanillaHudTabIntegration.isRendering());
    }

    public ExtendedStatsTabOverlay getOverlay() {
        if (overlay == null && mc != null && mc.ingameGUI != null && config != null) {
            overlay = new ExtendedStatsTabOverlay(mc, config);
        }
        return overlay;
    }

    private boolean isExtendedModeActive(StatScope scope) {
        return config != null
            && config.tabStats
            && config.extendedTabStatsView
            && scope != null
            && mc != null
            && mc.thePlayer != null
            && mc.theWorld != null;
    }

    private boolean shouldResetScroll(StatScope scope) {
        GameSnapshot snapshot = HypixelFeatures.getInstance().getGameSnapshot();
        long sessionId = snapshot == null ? Long.MIN_VALUE : snapshot.getSessionId();
        int dimensionId = (mc == null || mc.theWorld == null || mc.theWorld.provider == null)
            ? Integer.MIN_VALUE : mc.theWorld.provider.getDimensionId();
        boolean reset = !wasActiveLastFrame || scope != lastScope
            || sessionId != lastSessionId || dimensionId != lastDimensionId;
        wasActiveLastFrame = true;
        lastScope = scope;
        lastSessionId = sessionId;
        lastDimensionId = dimensionId;
        return reset;
    }

    private void resetIfNeeded() {
        if (!wasActiveLastFrame) return;
        ExtendedStatsTabOverlay statsOverlay = getOverlay();
        if (statsOverlay != null) statsOverlay.resetScroll();
        wasActiveLastFrame = false;
        lastScope = null;
        lastSessionId = Long.MIN_VALUE;
        lastDimensionId = Integer.MIN_VALUE;
    }

    private void onTabReleased(long now) {
        long holdMs = tabPressStartedAtMs == NO_TIME ? Long.MAX_VALUE : now - tabPressStartedAtMs;
        tabPressStartedAtMs = NO_TIME;
        if (config == null || !config.extendedTabStatsDoubleTapPin || holdMs > MAX_TAP_HOLD_MS) {
            pendingTapReleaseAtMs = NO_TIME;
            return;
        }
        if (pendingTapReleaseAtMs != NO_TIME && now - pendingTapReleaseAtMs <= DOUBLE_TAP_WINDOW_MS) {
            pinnedByDoubleTap = true;
            pendingTapReleaseAtMs = NO_TIME;
        } else {
            pendingTapReleaseAtMs = now;
        }
    }

    private void clearDoubleTapState() {
        pinnedByDoubleTap = false;
        tabPressStartedAtMs = NO_TIME;
        pendingTapReleaseAtMs = NO_TIME;
    }

    //? if forge {
    /*private boolean physicalTabDown() {
        int code = mc.gameSettings.keyBindPlayerList.getKeyCode();
        return code < 0 ? org.lwjgl.input.Mouse.isButtonDown(code + 100)
            : code > 0 && org.lwjgl.input.Keyboard.isKeyDown(code);
    }
    *///?}

    private boolean isTabKeyDown() {
        return mc != null && mc.gameSettings != null && mc.gameSettings.keyBindPlayerList != null
            //? if ornithe {
            && mc.gameSettings.keyBindPlayerList.isKeyDown();
            //?} else {
            /*&& physicalTabDown();
            *///?}
    }
}
