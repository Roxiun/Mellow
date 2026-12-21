package com.roxiun.mellow.feature.requestpopup;

import com.roxiun.mellow.config.MellowOneConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.client.settings.KeyBinding;
//? if ornithe {
import com.roxiun.mellow.platform.event.RenderGameOverlayEvent;
import org.polyfrost.oneconfig.api.event.v1.events.KeyInputEvent;
import org.polyfrost.oneconfig.api.event.v1.invoke.impl.Subscribe;
//?} else {
/*import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.InputEvent;
*///?}
import org.lwjgl.input.Keyboard;

/** Renders the active friend/party request popup and routes accept/deny keybinds. */
public final class RequestPopupOverlay {

    private static final int MIN_WIDTH = 212;
    private static final int HEIGHT = 46;
    private static final int SCREEN_MARGIN = 12;
    private static final int TOP_CENTER_Y = 50;
    private static final int TOP_CORNER_Y = 12;
    private static final int BOTTOM_MARGIN = 14;

    private static final int COLOR_BG = 0xBE141414;
    private static final int COLOR_BORDER = 0xDC373737;
    private static final int COLOR_PROGRESS_BG = 0xBE464646;
    private static final int COLOR_PROGRESS_FILL = 0xDC82DC82;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final MellowOneConfig config;
    private final RequestPopupManager popupManager;
    private final KeyBinding acceptKeybind;
    private final KeyBinding denyKeybind;

    public RequestPopupOverlay(
        MellowOneConfig config,
        RequestPopupManager popupManager,
        KeyBinding acceptKeybind,
        KeyBinding denyKeybind
    ) {
        this.config = config;
        this.popupManager = popupManager;
        this.acceptKeybind = acceptKeybind;
        this.denyKeybind = denyKeybind;
    }

    //? if ornithe {
    @Subscribe
    //?} else {
    /*@SubscribeEvent
    *///?}
    public void onRenderOverlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL
            || mc == null
            || mc.fontRendererObj == null
            || popupManager == null) {
            return;
        }
        RequestPopupManager.ActiveRequest active = popupManager.getActiveRequest();
        if (active != null) {
            renderPopup(active);
        }
    }

    //? if ornithe {
    @Subscribe
    public void onKeyInput(KeyInputEvent event) {
    //?} else {
    /*@SubscribeEvent
    public void onKeyInput(InputEvent.KeyInputEvent event) {
    *///?}
        if (config == null
            || popupManager == null
            || !config.requestPopupsEnabled
            //? if ornithe {
            || event.key == 0 || !event.isPressed()
            //?} else {
            /*|| !Keyboard.getEventKeyState()
            *///?}
            || mc == null
            || mc.currentScreen != null) {
            return;
        }
        int keyCode = Keyboard.getEventKey();
        if (keyCode <= 0) {
            return;
        }
        if (acceptKeybind != null && keyCode == acceptKeybind.getKeyCode()) {
            popupManager.handleDecision(true);
        } else if (denyKeybind != null && keyCode == denyKeybind.getKeyCode()) {
            popupManager.handleDecision(false);
        }
    }

    private void renderPopup(RequestPopupManager.ActiveRequest active) {
        FontRenderer font = mc.fontRendererObj;
        ScaledResolution res = new ScaledResolution(mc);

        String title = active.getDisplayText();
        String keyHints = "§a[" + keyName(acceptKeybind) + "] Accept §c[" + keyName(denyKeybind) + "] Deny";
        int titleWidth = font.getStringWidth(title);
        int hintWidth = font.getStringWidth(keyHints);
        int width = Math.max(MIN_WIDTH, Math.max(titleWidth, hintWidth) + 20);

        int posIndex = config == null ? 0 : config.requestPopupPosition;
        int x;
        int y;
        if (posIndex == 1) {
            x = res.getScaledWidth() - width - SCREEN_MARGIN;
            y = TOP_CORNER_Y;
        } else if (posIndex >= 2) {
            x = res.getScaledWidth() - width - SCREEN_MARGIN;
            y = res.getScaledHeight() - HEIGHT - BOTTOM_MARGIN;
        } else {
            x = (res.getScaledWidth() - width) / 2;
            y = TOP_CENTER_Y;
        }
        x = Math.max(SCREEN_MARGIN, x);
        y = Math.max(SCREEN_MARGIN, y);

        Gui.drawRect(x, y, x + width, y + HEIGHT, COLOR_BG);
        Gui.drawRect(x, y, x + width, y + 1, COLOR_BORDER);
        Gui.drawRect(x, y + HEIGHT - 1, x + width, y + HEIGHT, COLOR_BORDER);
        Gui.drawRect(x, y, x + 1, y + HEIGHT, COLOR_BORDER);
        Gui.drawRect(x + width - 1, y, x + width, y + HEIGHT, COLOR_BORDER);

        font.drawStringWithShadow(title, x + (width - titleWidth) / 2, y + 10, 0xFFFFFF);
        font.drawStringWithShadow(keyHints, x + (width - hintWidth) / 2, y + 24, 0xFFFFFF);

        float progress = active.getRemainingProgress(System.currentTimeMillis());
        int barWidth = width - 2;
        int fillWidth = (int) (barWidth * progress);
        int barY = y + HEIGHT - 3;
        Gui.drawRect(x + 1, barY, x + 1 + barWidth, barY + 2, COLOR_PROGRESS_BG);
        if (fillWidth > 0) {
            Gui.drawRect(x + 1, barY, x + 1 + fillWidth, barY + 2, COLOR_PROGRESS_FILL);
        }
    }

    private static String keyName(KeyBinding binding) {
        return binding == null ? "?" : GameSettings.getKeyDisplayString(binding.getKeyCode());
    }
}
