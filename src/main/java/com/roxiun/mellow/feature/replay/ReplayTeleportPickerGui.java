package com.roxiun.mellow.feature.replay;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Team-grouped player teleport menu during replay playback. */
public final class ReplayTeleportPickerGui extends GuiScreen {

    private static final int PANEL_WIDTH = 220;
    private static final int PANEL_HEIGHT = 180;
    private static final int ROW_HEIGHT = 12;

    private final ReplayPlaybackSession session;
    private List<Row> rows = Collections.emptyList();
    private int panelX, panelY, listX, listY, listWidth, visibleRowCount, scrollOffset;
    private int ticksSinceRefresh;

    public ReplayTeleportPickerGui(ReplayPlaybackSession session) {
        this.session = session;
    }

    @Override
    public void initGui() {
        panelX = (width - PANEL_WIDTH) / 2;
        panelY = (height - PANEL_HEIGHT) / 2;
        listX = panelX + 12;
        listY = panelY + 28;
        listWidth = PANEL_WIDTH - 24;
        visibleRowCount = Math.max(1, (PANEL_HEIGHT - 48) / ROW_HEIGHT);
        refreshRows();
    }

    @Override
    public void updateScreen() {
        if (++ticksSinceRefresh >= 10) {
            ticksSinceRefresh = 0;
            refreshRows();
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawRect(panelX, panelY, panelX + PANEL_WIDTH, panelY + PANEL_HEIGHT, 0xE0101010);
        drawRect(panelX + 1, panelY + 1, panelX + PANEL_WIDTH - 1, panelY + PANEL_HEIGHT - 1, 0xE0252530);
        drawCenteredString(fontRendererObj, "§dReplay Players", panelX + PANEL_WIDTH / 2, panelY + 10, 0xFFFFFF);
        drawCenteredString(fontRendererObj, "§7Click a player to teleport", panelX + PANEL_WIDTH / 2, panelY + PANEL_HEIGHT - 14, 0xFFFFFF);

        if (rows.isEmpty()) {
            drawCenteredString(fontRendererObj, "§7No replay players available.", panelX + PANEL_WIDTH / 2, panelY + PANEL_HEIGHT / 2 - 4, 0xFFFFFF);
            super.drawScreen(mouseX, mouseY, partialTicks);
            return;
        }

        int end = Math.min(rows.size(), scrollOffset + visibleRowCount);
        for (int i = scrollOffset; i < end; i++) {
            Row row = rows.get(i);
            int rowY = listY + (i - scrollOffset) * ROW_HEIGHT;
            boolean hovered = mouseX >= listX - 2 && mouseX < listX + listWidth + 2 && mouseY >= rowY - 1 && mouseY < rowY + ROW_HEIGHT - 1;
            if (row.targetName != null && hovered) {
                drawRect(listX - 2, rowY - 1, listX + listWidth + 2, rowY + ROW_HEIGHT - 1, 0x40FFFFFF);
            }
            fontRendererObj.drawStringWithShadow(row.label, row.header ? listX : listX + 6, rowY + 2, 0xFFFFFF);
        }

        if (rows.size() > visibleRowCount) {
            drawCenteredString(fontRendererObj, "§8Mouse wheel to scroll", panelX + PANEL_WIDTH / 2, panelY + PANEL_HEIGHT - 26, 0xFFFFFF);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    @Override
    //? if ornithe {
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
    //?} else {
    /*protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
    *///?}
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (mouseButton != 0) return;
        int end = Math.min(rows.size(), scrollOffset + visibleRowCount);
        for (int i = scrollOffset; i < end; i++) {
            Row row = rows.get(i);
            if (row.targetName == null) continue;
            int rowY = listY + (i - scrollOffset) * ROW_HEIGHT;
            if (mouseX >= listX - 2 && mouseX < listX + listWidth + 2 && mouseY >= rowY - 1 && mouseY < rowY + ROW_HEIGHT - 1) {
                session.teleportToPlayer(row.targetName);
                mc.displayGuiScreen(null);
                return;
            }
        }
    }

    @Override
    //? if ornithe {
    public void handleMouseInput() {
    //?} else {
    /*public void handleMouseInput() throws IOException {
    *///?}
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && rows.size() > visibleRowCount) {
            scrollOffset = Math.max(0, Math.min(rows.size() - visibleRowCount, scrollOffset + (wheel > 0 ? -1 : 1)));
        }
    }

    @Override
    //? if ornithe {
    protected void keyTyped(char typedChar, int keyCode) {
    //?} else {
    /*protected void keyTyped(char typedChar, int keyCode) throws IOException {
    *///?}
        if (keyCode == Keyboard.KEY_ESCAPE) { mc.displayGuiScreen(null); return; }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private void refreshRows() {
        List<ReplayPlaybackSession.TeleportTarget> targets = session.getTeleportTargets();
        if (targets.isEmpty()) {
            rows = Collections.emptyList();
            scrollOffset = 0;
            return;
        }
        List<Row> built = new ArrayList<>();
        String lastKey = "";
        for (ReplayPlaybackSession.TeleportTarget target : targets) {
            if (!target.getTeamSortKey().equals(lastKey)) {
                built.add(new Row(true, target.getTeamLabel(), null));
                lastKey = target.getTeamSortKey();
            }
            built.add(new Row(false, target.getDisplayName(), target.getName()));
        }
        rows = built;
        scrollOffset = Math.max(0, Math.min(Math.max(0, rows.size() - visibleRowCount), scrollOffset));
    }

    private static final class Row {
        final boolean header;
        final String label;
        final String targetName;

        Row(boolean header, String label, String targetName) {
            this.header = header;
            this.label = label;
            this.targetName = targetName;
        }
    }
}
