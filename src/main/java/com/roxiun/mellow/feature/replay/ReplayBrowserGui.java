package com.roxiun.mellow.feature.replay;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

/** Modal replay browser with async catalog loading/opening and pre-formatted row metadata. */
public final class ReplayBrowserGui extends GuiScreen {

    private static final int PANEL_WIDTH = 360;
    private static final int PANEL_HEIGHT = 232;
    private static final int LIST_WIDTH = 166;
    private static final int ROW_HEIGHT = 34;

    private static final class RowView {
        final ReplayData.CatalogEntry entry;
        final String id;
        final String map;
        final String mode;
        final String duration;
        final String startedAt;
        final String packetCount;

        RowView(ReplayData.CatalogEntry entry, SimpleDateFormat dateFmt) {
            this.entry = entry;
            ReplayData.Metadata m = entry.getMetadata();
            this.id = safe(m.getReplayId());
            this.map = safe(m.getMap());
            this.mode = safe(m.getMode());
            this.duration = formatDuration(m.getDurationMs());
            this.startedAt = m.getStartedAt() <= 0L ? "Unknown" : dateFmt.format(new Date(m.getStartedAt()));
            this.packetCount = String.valueOf(m.getPacketCount());
        }
    }

    private final ReplayManager replayManager;
    private List<RowView> rows = Collections.emptyList();
    private boolean loading = true;
    private boolean opening;
    private int panelX, panelY, listX, listY, listHeight, visibleRowCount, scrollOffset;
    private int selectedIndex = -1;
    private String pendingDeleteReplayId;
    private String statusMessage;
    private long statusExpiresAt;
    private long lastSelectionClickAt;
    private GuiButton openButton, deleteButton, refreshButton;

    public ReplayBrowserGui(ReplayManager replayManager) {
        this.replayManager = replayManager;
    }

    @Override
    public void initGui() {
        panelX = (width - PANEL_WIDTH) / 2;
        panelY = (height - PANEL_HEIGHT) / 2;
        listX = panelX + 12;
        listY = panelY + 28;
        listHeight = PANEL_HEIGHT - 64;
        visibleRowCount = Math.max(1, listHeight / ROW_HEIGHT);

        buttonList.clear();
        openButton = new GuiButton(0, panelX + PANEL_WIDTH - 176, panelY + PANEL_HEIGHT - 26, 48, 20, "Open");
        deleteButton = new GuiButton(1, panelX + PANEL_WIDTH - 124, panelY + PANEL_HEIGHT - 26, 56, 20, "Delete");
        refreshButton = new GuiButton(2, panelX + PANEL_WIDTH - 64, panelY + PANEL_HEIGHT - 26, 52, 20, "Refresh");
        buttonList.add(openButton);
        buttonList.add(deleteButton);
        buttonList.add(refreshButton);

        refreshEntries(null);
    }

    @Override
    public void updateScreen() {
        if (statusMessage != null && System.currentTimeMillis() >= statusExpiresAt) {
            statusMessage = null;
            clearDeleteConfirmation();
        }
        updateButtons();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        drawRect(panelX, panelY, panelX + PANEL_WIDTH, panelY + PANEL_HEIGHT, 0xE0101010);
        drawRect(panelX + 1, panelY + 1, panelX + PANEL_WIDTH - 1, panelY + PANEL_HEIGHT - 1, 0xE0252530);
        drawCenteredString(fontRendererObj, "§dMellow Replays", panelX + PANEL_WIDTH / 2, panelY + 10, 0xFFFFFF);

        drawRect(listX, listY - 12, listX + LIST_WIDTH, listY + listHeight, 0x28000000);
        drawRect(listX + LIST_WIDTH + 10, listY - 12, panelX + PANEL_WIDTH - 12, listY + listHeight, 0x28000000);
        fontRendererObj.drawStringWithShadow("§fSaved Replays", listX, listY - 10, 0xFFFFFF);
        fontRendererObj.drawStringWithShadow("§fReplay Details", listX + LIST_WIDTH + 16, listY - 10, 0xFFFFFF);

        drawReplayList(mouseX, mouseY);
        drawReplayDetails();

        String footer = statusMessage != null
            ? statusMessage
            : (!rows.isEmpty() ? "§8Enter to open, Delete twice to remove" : null);
        if (footer != null) {
            fontRendererObj.drawStringWithShadow(footer, panelX + 12, panelY + PANEL_HEIGHT - 20, 0xFFFFFF);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawReplayList(int mouseX, int mouseY) {
        if (rows.isEmpty()) {
            drawCenteredString(
                fontRendererObj,
                loading ? "§7Loading replays..." : "§7No saved replays yet.",
                listX + LIST_WIDTH / 2, listY + listHeight / 2 - 4, 0xFFFFFF
            );
            return;
        }
        int end = Math.min(rows.size(), scrollOffset + visibleRowCount);
        for (int i = scrollOffset; i < end; i++) {
            RowView row = rows.get(i);
            int rowY = listY + (i - scrollOffset) * ROW_HEIGHT;
            boolean hovered = isInside(mouseX, mouseY, listX, rowY, LIST_WIDTH, ROW_HEIGHT - 2);
            int bg = i == selectedIndex ? 0x50D94FD2 : (hovered ? 0x32FFFFFF : 0x18000000);
            drawRect(listX, rowY, listX + LIST_WIDTH, rowY + ROW_HEIGHT - 2, bg);
            fontRendererObj.drawStringWithShadow(trim(row.id, LIST_WIDTH - 10), listX + 6, rowY + 5, 0xFFFFFF);
            fontRendererObj.drawStringWithShadow("§7" + trim(row.map, LIST_WIDTH - 16), listX + 6, rowY + 16, 0xFFFFFF);
            fontRendererObj.drawStringWithShadow("§8" + row.duration + "  " + trim(row.mode, LIST_WIDTH - 48), listX + 6, rowY + 26, 0xFFFFFF);
        }
    }

    private void drawReplayDetails() {
        int detailX = listX + LIST_WIDTH + 16;
        int detailY = listY + 4;
        int lh = 13;
        RowView selected = getSelectedRow();
        if (selected == null) {
            fontRendererObj.drawStringWithShadow("§7Select a replay to inspect it.", detailX, detailY, 0xFFFFFF);
            return;
        }
        ReplayData.Metadata m = selected.entry.getMetadata();
        drawDetail(detailX, detailY, "Id", selected.id);
        drawDetail(detailX, detailY + lh, "Map", selected.map);
        drawDetail(detailX, detailY + lh * 2, "Mode", selected.mode);
        drawDetail(detailX, detailY + lh * 3, "Viewer", safe(m.getViewerName()));
        drawDetail(detailX, detailY + lh * 4, "Server", safe(m.getServerName()));
        drawDetail(detailX, detailY + lh * 5, "Game", safe(m.getGameType()));
        drawDetail(detailX, detailY + lh * 6, "Started", selected.startedAt);
        drawDetail(detailX, detailY + lh * 7, "Duration", selected.duration);
        drawDetail(detailX, detailY + lh * 8, "Packets", selected.packetCount);
        fontRendererObj.drawSplitString(
            "§7Double-click a replay or press §fOpen§7 to start playback.",
            detailX, detailY + lh * 10, PANEL_WIDTH - LIST_WIDTH - 34, 0xFFFFFF
        );
    }

    private void drawDetail(int x, int y, String label, String value) {
        fontRendererObj.drawStringWithShadow("§8" + label, x, y, 0xFFFFFF);
        fontRendererObj.drawStringWithShadow("§f" + trim(value, PANEL_WIDTH - LIST_WIDTH - 86), x + 52, y, 0xFFFFFF);
    }

    @Override
    //? if ornithe {
    protected void actionPerformed(GuiButton button) {
    //?} else {
    /*protected void actionPerformed(GuiButton button) throws IOException {
    *///?}
        if (button == null || !button.enabled) return;
        if (button.id == 0) openSelectedReplay();
        else if (button.id == 1) deleteSelectedReplay();
        else if (button.id == 2) refreshEntries(getSelectedReplayId());
    }

    @Override
    //? if ornithe {
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
    //?} else {
    /*protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
    *///?}
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (mouseButton != 0 || rows.isEmpty()) return;
        int end = Math.min(rows.size(), scrollOffset + visibleRowCount);
        int clicked = -1;
        for (int i = scrollOffset; i < end; i++) {
            int rowY = listY + (i - scrollOffset) * ROW_HEIGHT;
            if (isInside(mouseX, mouseY, listX, rowY, LIST_WIDTH, ROW_HEIGHT - 2)) {
                clicked = i;
                break;
            }
        }
        if (clicked < 0) return;
        long now = System.currentTimeMillis();
        boolean dbl = clicked == selectedIndex && (now - lastSelectionClickAt) <= 250L;
        selectedIndex = clicked;
        lastSelectionClickAt = now;
        clearDeleteConfirmation();
        updateButtons();
        if (dbl) openSelectedReplay();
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
            scrollOffset += wheel > 0 ? -1 : 1;
            clampScrollOffset();
        }
    }

    @Override
    //? if ornithe {
    protected void keyTyped(char typedChar, int keyCode) {
    //?} else {
    /*protected void keyTyped(char typedChar, int keyCode) throws IOException {
    *///?}
        if (keyCode == Keyboard.KEY_ESCAPE) { mc.displayGuiScreen(null); return; }
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) { openSelectedReplay(); return; }
        if (keyCode == Keyboard.KEY_DELETE || keyCode == Keyboard.KEY_BACK) { deleteSelectedReplay(); return; }
        super.keyTyped(typedChar, keyCode);
    }

    private void refreshEntries(String preserveId) {
        loading = true;
        updateButtons();
        replayManager.listReplaysAsync(entries -> {
            loading = false;
            SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ENGLISH);
            List<RowView> built = new ArrayList<>(entries.size());
            for (ReplayData.CatalogEntry entry : entries) {
                built.add(new RowView(entry, fmt));
            }
            rows = built;
            if (rows.isEmpty()) {
                selectedIndex = -1;
                scrollOffset = 0;
            } else {
                selectedIndex = findIndex(preserveId);
                if (selectedIndex < 0) selectedIndex = 0;
                clampScrollOffset();
            }
            clearDeleteConfirmation();
            updateButtons();
        });
    }

    private void openSelectedReplay() {
        RowView selected = getSelectedRow();
        if (selected == null || opening) return;
        opening = true;
        setStatus("§7Loading replay...");
        updateButtons();
        replayManager.openReplayAsync(selected.entry, ok -> {
            opening = false;
            if (Boolean.TRUE.equals(ok)) {
                mc.displayGuiScreen(null);
            } else {
                setStatus("§cFailed to open replay.");
                updateButtons();
            }
        });
    }

    private void deleteSelectedReplay() {
        RowView selected = getSelectedRow();
        if (selected == null || opening) return;
        if (!selected.id.equals(pendingDeleteReplayId)) {
            pendingDeleteReplayId = selected.id;
            deleteButton.displayString = "Confirm";
            setStatus("§cClick delete again to remove §f" + selected.id + "§c.");
            return;
        }
        if (replayManager.deleteReplay(selected.id)) {
            setStatus("§7Deleted replay §f" + selected.id + "§7.");
            refreshEntries(null);
        } else {
            clearDeleteConfirmation();
            setStatus("§cReplay no longer exists.");
        }
    }

    private void clearDeleteConfirmation() {
        pendingDeleteReplayId = null;
        if (deleteButton != null) deleteButton.displayString = "Delete";
    }

    private void updateButtons() {
        boolean usable = !opening && getSelectedRow() != null;
        if (openButton != null) openButton.enabled = usable;
        if (deleteButton != null) deleteButton.enabled = usable;
        if (refreshButton != null) refreshButton.enabled = !opening && !loading;
    }

    private RowView getSelectedRow() {
        return selectedIndex >= 0 && selectedIndex < rows.size() ? rows.get(selectedIndex) : null;
    }

    private String getSelectedReplayId() {
        RowView row = getSelectedRow();
        return row == null ? null : row.id;
    }

    private int findIndex(String replayId) {
        if (replayId == null || replayId.trim().isEmpty()) return -1;
        for (int i = 0; i < rows.size(); i++) {
            if (replayId.equalsIgnoreCase(rows.get(i).id)) return i;
        }
        return -1;
    }

    private void clampScrollOffset() {
        int max = Math.max(0, rows.size() - visibleRowCount);
        if (selectedIndex >= 0 && selectedIndex < scrollOffset) scrollOffset = selectedIndex;
        else if (selectedIndex >= 0 && selectedIndex >= scrollOffset + visibleRowCount) scrollOffset = selectedIndex - visibleRowCount + 1;
        scrollOffset = Math.max(0, Math.min(max, scrollOffset));
    }

    private void setStatus(String message) {
        statusMessage = message;
        statusExpiresAt = System.currentTimeMillis() + 2500L;
    }

    private String trim(String text, int maxWidth) {
        return fontRendererObj.trimStringToWidth(text, Math.max(0, maxWidth));
    }

    private static String formatDuration(int durationMs) {
        int sec = Math.max(0, durationMs / 1000);
        int min = sec / 60;
        sec %= 60;
        return min >= 60
            ? String.format(Locale.ENGLISH, "%dh %02dm %02ds", min / 60, min % 60, sec)
            : String.format(Locale.ENGLISH, "%02d:%02d", min, sec);
    }

    private static String safe(String value) {
        return value == null || value.trim().isEmpty() ? "Unknown" : value;
    }

    private static boolean isInside(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && my >= y && mx < x + w && my < y + h;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
