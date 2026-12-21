package com.roxiun.mellow.feature.stats.tab;

import com.google.common.collect.ComparisonChain;
import com.google.common.collect.Ordering;
import com.mojang.authlib.GameProfile;
import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.api.tags.PlayerTag;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.feature.tags.TagPolicy;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.mixin.PlayerTabOverlayAccessor;
import com.roxiun.mellow.stats.StatDefinition;
import com.roxiun.mellow.stats.StatFormatting;
import com.roxiun.mellow.stats.StatScope;
import com.roxiun.mellow.util.FormattingUtils;
import com.roxiun.mellow.util.PlayerUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiPlayerTabOverlay;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.scoreboard.IScoreObjectiveCriteria;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldSettings;

/**
 * Single-pass extended stats tab overlay.
 * {@link #measure} computes every cell string, header, and row flag once into {@link Layout},
 * and {@link #drawBody} renders directly from that snapshot with zero recomputation.
 */
public final class ExtendedStatsTabOverlay extends Gui {

    private static final Ordering<NetworkPlayerInfo> PLAYER_ORDERING = Ordering.from(new PlayerComparator());
    private static final Pattern STRIP_BOLD = Pattern.compile("(?i)§l");
    private static final Pattern COLOR_OR_RESET = Pattern.compile("(?i)(§[0-9a-fr])");

    private static final int MAX_TAB_PLAYERS = 80;
    private static final int TOP_Y = 10;
    private static final int BORDER = 4;
    private static final int HEADER_HEIGHT = 11;
    private static final int ENTRY_HEIGHT = 9;
    private static final int CELL_PADDING_X = 3;
    private static final int OUTER_PADDING_X = 6;
    private static final int TEAM_MODE_OWN_COLUMN = 0;
    private static final int TEAM_MODE_HIDE_HEADER = 1;
    private static final int TEAM_MODE_COMBINE_NAME = 2;
    private static final int TEAM_MODE_COMBINE_STARS = 3;
    private static final int HEAD_ICON_SIZE = 8;
    private static final int HEAD_TEXT_GAP = 2;
    private static final int TEAM_COLLAPSED_GAP = 1;

    private final Minecraft mc;
    private final MellowOneConfig config;
    private int scrollIndex;
    private int maxVisiblePlayers = 1;

    public ExtendedStatsTabOverlay(Minecraft mcIn, MellowOneConfig config) {
        this.mc = mcIn;
        this.config = config;
    }

    /** Immutable per-frame measurement + precomputed cell matrix shared by sizing and rendering. */
    public static final class Layout {
        private final StatScope scope;
        private final List<NetworkPlayerInfo> players;
        private final StatDefinition[] definitions;
        private final String[] headers;
        private final int[] widths;
        private final int[] gaps;
        private final String[][] cells;
        private final boolean[] taggedRows;
        private final int combineTeamTargetIndex;
        private final boolean showHeads;
        private final int tableWidth;
        private final int width;
        private final int bodyHeight;
        private final int totalHeight;
        private final int headerHeight;
        private final float scale;
        private final int visibleCount;
        private final int objectiveWidth;
        private final ScoreObjective objective;

        Layout(
            StatScope scope,
            List<NetworkPlayerInfo> players,
            StatDefinition[] definitions,
            String[] headers,
            int[] widths,
            int[] gaps,
            String[][] cells,
            boolean[] taggedRows,
            int combineTeamTargetIndex,
            boolean showHeads,
            int tableWidth,
            int width,
            int bodyHeight,
            int totalHeight,
            int headerHeight,
            float scale,
            int visibleCount,
            int objectiveWidth,
            ScoreObjective objective
        ) {
            this.scope = scope;
            this.players = players;
            this.definitions = definitions;
            this.headers = headers;
            this.widths = widths;
            this.gaps = gaps;
            this.cells = cells;
            this.taggedRows = taggedRows;
            this.combineTeamTargetIndex = combineTeamTargetIndex;
            this.showHeads = showHeads;
            this.tableWidth = tableWidth;
            this.width = width;
            this.bodyHeight = bodyHeight;
            this.totalHeight = totalHeight;
            this.headerHeight = headerHeight;
            this.scale = scale;
            this.visibleCount = visibleCount;
            this.objectiveWidth = objectiveWidth;
            this.objective = objective;
        }

        public StatScope scope() { return scope; }
        public List<NetworkPlayerInfo> players() { return players; }
        public int tableWidth() { return tableWidth; }
        public int width() { return width; }
        public int bodyHeight() { return bodyHeight; }
        public int totalHeight() { return totalHeight; }
        public int headerHeight() { return headerHeight; }
        public float scale() { return scale; }
        public int visibleCount() { return visibleCount; }
        public int objectiveWidth() { return objectiveWidth; }
        public ScoreObjective objective() { return objective; }
    }

    public Layout measure(
        StatScope scope,
        int screenWidth,
        int screenHeight,
        IChatComponent header,
        IChatComponent footer,
        ScoreObjective objective
    ) {
        FontRenderer font = mc.fontRendererObj;
        GameSnapshot snapshot = HypixelFeatures.getInstance().getGameSnapshot();
        List<NetworkPlayerInfo> players = collectPlayers(mc.getNetHandler(), snapshot);
        List<Integer> rawColumns = ExtendedTabStatsColumns.getConfiguredColumns(scope, config);
        if (rawColumns.isEmpty()) {
            rawColumns = new ArrayList<>(Arrays.asList(0, 2));
        }

        boolean hasTagsColumn = false;
        boolean hasHealthColumn = false;
        for (int col : rawColumns) {
            StatDefinition def = ExtendedTabStatsColumns.definition(scope, col);
            if (def != null) {
                if (def.style() == StatDefinition.Style.TAGS) hasTagsColumn = true;
                else if (def.style() == StatDefinition.Style.HEALTH) hasHealthColumn = true;
            }
        }
        boolean keepTagsInName = !hasTagsColumn;

        int teamMode = getTeamColumnMode();
        int combineTargetIndex = -1;
        List<StatDefinition> defList = new ArrayList<>(rawColumns.size());
        for (int col : rawColumns) {
            StatDefinition def = ExtendedTabStatsColumns.definition(scope, col);
            if (def != null) {
                defList.add(def);
            }
        }
        if (teamMode == TEAM_MODE_COMBINE_NAME || teamMode == TEAM_MODE_COMBINE_STARS) {
            int teamIdx = indexOfStyle(defList, StatDefinition.Style.TEAM);
            if (teamIdx >= 0) {
                int targetIdx = findCombineTarget(defList, teamIdx, teamMode == TEAM_MODE_COMBINE_STARS);
                if (targetIdx >= 0) {
                    defList.remove(teamIdx);
                    if (targetIdx > teamIdx) {
                        targetIdx--;
                    }
                    combineTargetIndex = targetIdx;
                }
            }
        }

        int colCount = defList.size();
        int playerCount = players.size();
        StatDefinition[] definitions = defList.toArray(new StatDefinition[colCount]);
        String[] headers = new String[colCount];
        int[] widths = new int[colCount];
        int[] gaps = new int[colCount];
        String[][] cells = new String[playerCount][colCount];
        boolean[] taggedRows = new boolean[playerCount];

        boolean showHeads = shouldShowHeads();
        boolean hideTeamHeader = teamMode == TEAM_MODE_HIDE_HEADER;
        boolean stripPadding = config != null && config.extendedTabStatsStripCombinedTeamPadding;
        boolean highlightTagged = Mellow.config != null && Mellow.config.highlightTaggedPlayers;

        for (int c = 0; c < colCount; c++) {
            StatDefinition def = definitions[c];
            String label = (def.style() == StatDefinition.Style.TEAM && hideTeamHeader)
                ? ""
                : formatHeader(titleCaseLabel(def.label()));
            headers[c] = label;
            widths[c] = Math.max(
                minColumnWidth(def, showHeads, hideTeamHeader),
                label.isEmpty() ? 0 : font.getStringWidth(label) + CELL_PADDING_X * 2
            );
            gaps[c] = (hideTeamHeader && def.style() == StatDefinition.Style.TEAM)
                ? TEAM_COLLAPSED_GAP
                : ExtendedTabStatsColumns.COLUMN_GAP;
        }

        for (int r = 0; r < playerCount; r++) {
            NetworkPlayerInfo info = players.get(r);
            GameProfile profile = info == null ? null : info.getGameProfile();
            String playerName = profile == null ? null : profile.getName();
            UUID playerUuid = profile == null ? null : profile.getId();

            if (playerName == null || playerName.isEmpty()) {
                Arrays.fill(cells[r], "");
                continue;
            }

            TabStats stats = Mellow.tabStats.get(playerName);
            String resolvedRealName = Mellow.nickUtils == null ? null : Mellow.nickUtils.getResolvedRealNameForNick(playerName);
            boolean isNicked = Mellow.nickUtils != null && Mellow.nickUtils.isNicked(playerName);
            if (resolvedRealName != null && Mellow.nickUtils != null) {
                stats = Mellow.nickUtils.getResolvedTabStatsForNick(playerName, scope);
            }

            boolean blacklisted = playerUuid != null && Mellow.blacklistManager != null && Mellow.blacklistManager.contains(playerUuid);
            boolean annoylisted = playerUuid != null && Mellow.annoylistManager != null && Mellow.annoylistManager.contains(playerUuid);
            List<PlayerTag> visibleTags = stats == null ? java.util.Collections.emptyList() : TagPolicy.visible(stats.getTags(), Mellow.config);
            taggedRows[r] = highlightTagged && (blacklisted || annoylisted || !visibleTags.isEmpty());

            // Resolve team prefix/suffix ONCE per player instead of once per cell.
            String teamPrefix = "";
            String teamSuffix = "";
            ScorePlayerTeam team = resolveTeam(info, playerName);
            if (team != null) {
                String rawPrefix = team.getColorPrefix();
                int len = rawPrefix == null ? 0 : rawPrefix.length();
                if (len == 10) {
                    teamPrefix = rawPrefix;
                    teamSuffix = team.getColorSuffix() == null ? "" : team.getColorSuffix();
                } else if (len == 8) {
                    teamPrefix = rawPrefix;
                }
            }
            String teamColor = PlayerUtils.getTeamColor(teamPrefix);

            for (int c = 0; c < colCount; c++) {
                StatDefinition def = definitions[c];
                String value = resolveCellValue(
                    def, info, playerName, playerUuid, teamPrefix, teamSuffix, teamColor,
                    stats, isNicked, resolvedRealName, snapshot, keepTagsInName,
                    blacklisted, annoylisted, visibleTags
                );
                if (c == combineTargetIndex && !teamPrefix.trim().isEmpty()) {
                    value = combineTeamValue(teamPrefix, value, stripPadding);
                }
                cells[r][c] = value;

                int extra = def.style() == StatDefinition.Style.NAME && showHeads ? HEAD_ICON_SIZE + HEAD_TEXT_GAP : 0;
                int cellW = font.getStringWidth(value) + CELL_PADDING_X * 2 + extra;
                if (cellW > widths[c]) {
                    widths[c] = cellW;
                }
            }
        }

        int tableWidth = 0;
        for (int c = 0; c < colCount; c++) {
            int maxW = definitions[c].maximumWidth()
                + (definitions[c].style() == StatDefinition.Style.NAME && showHeads ? 10 : 0);
            widths[c] = Math.min(widths[c], maxW);
            tableWidth += widths[c];
            if (c < colCount - 1) {
                tableWidth += gaps[c];
            }
        }

        int objectiveWidth = measureObjectiveWidth(objective, players, hasHealthColumn, font);
        tableWidth += objectiveWidth;

        int available = Math.max(1, screenWidth - 50);
        float scale = Math.min(1F, (float) available / Math.max(1, tableWidth));
        int width = MathHelper.ceiling_float_int(tableWidth * scale);
        int textHeight = 0;
        for (IChatComponent text : new IChatComponent[] { header, footer }) {
            if (text == null) continue;
            List<String> lines = font.listFormattedStringToWidth(text.getFormattedText(), available);
            for (String line : lines) {
                width = Math.max(width, font.getStringWidth(line));
            }
            textHeight += lines.size() * font.FONT_HEIGHT + 1;
        }
        width += OUTER_PADDING_X * 2;

        int headerHeight = config.extendedTabStatsHeaders == 2 ? 0 : HEADER_HEIGHT + (hasRowBackgrounds() ? 1 : 0);
        int availableBody = Math.max(9, screenHeight - TOP_Y - textHeight - BORDER);
        int capacity = Math.max(1, (int) ((availableBody - 8) / scale - headerHeight) / getRowStep());
        boolean scrolls = playerCount > capacity;
        if (scrolls) {
            capacity = Math.max(1, capacity - 1);
        }
        maxVisiblePlayers = capacity;
        int count = Math.min(playerCount, capacity);
        scrollIndex = MathHelper.clamp_int(scrollIndex, 0, Math.max(0, playerCount - count));
        int pixels = MathHelper.ceiling_float_int((headerHeight + count * getRowStep() + (scrolls ? 9 : 0)) * scale);
        int bodyHeight = ((pixels + 8) / 9) * 9;

        return new Layout(
            scope, players, definitions, headers, widths, gaps, cells, taggedRows,
            combineTargetIndex, showHeads, tableWidth, width, bodyHeight, bodyHeight + textHeight,
            headerHeight, scale, count, objectiveWidth, objective
        );
    }

    public void drawBody(Layout layout, int screenWidth, int top, GuiPlayerTabOverlay vanilla) {
        //? if ornithe {
        ArgentumTabBatchCompat.Boundary batch = ArgentumTabBatchCompat.pause(vanilla);
        //?}
        GlStateManager.pushMatrix();
        try {
            FontRenderer font = mc.fontRendererObj;
            GlStateManager.translate(screenWidth / 2 - layout.tableWidth * layout.scale / 2, top, 0);
            GlStateManager.scale(layout.scale, layout.scale, 1);
            GlStateManager.color(1, 1, 1, 1);

            boolean rowBgs = hasRowBackgrounds();
            int rowStep = getRowStep();
            int textOffset = rowBgs ? 1 : 0;

            if (rowBgs && layout.headerHeight > 0) {
                drawRect(0, 0, layout.tableWidth, HEADER_HEIGHT, 0x20FFFFFF);
            }
            if (layout.headerHeight > 0) {
                drawHeaders(layout, textOffset, font);
                if (layout.objectiveWidth > 0) {
                    int scoreX = layout.tableWidth - layout.objectiveWidth;
                    String title = layout.objective.getRenderType() == IScoreObjectiveCriteria.EnumRenderType.HEARTS
                        ? "HP" : layout.objective.getDisplayName();
                    font.drawStringWithShadow(formatHeader(title), scoreX + 3, textOffset, -1);
                }
            }

            int scoreX = layout.tableWidth - layout.objectiveWidth;
            int end = Math.min(layout.players.size(), scrollIndex + layout.visibleCount);
            int y = layout.headerHeight;
            for (int row = scrollIndex; row < end; row++) {
                NetworkPlayerInfo info = layout.players.get(row);
                int bg = layout.taggedRows[row] ? 0x40550000 : (rowBgs ? 0x20FFFFFF : 0);
                if (bg != 0) {
                    drawRect(0, y, layout.tableWidth, y + rowStep - (rowBgs ? 1 : 0), bg);
                }
                drawRow(layout, row, info, y + textOffset, font);
                if (layout.objectiveWidth > 0 && info.getGameType() != WorldSettings.GameType.SPECTATOR) {
                    drawObjectiveScore(layout, vanilla, info, scoreX, y + textOffset, font);
                }
                y += rowStep;
            }
            if (layout.players.size() > layout.visibleCount) {
                String status = "§7" + (scrollIndex + 1) + "–" + end + " / " + layout.players.size();
                font.drawStringWithShadow(status, (layout.tableWidth - font.getStringWidth(status)) / 2, y, -1);
            }
        } finally {
            //? if ornithe {
            try {
                batch.flushIcons();
            } finally {
                GlStateManager.popMatrix();
                GlStateManager.color(1, 1, 1, 1);
                batch.resume();
            }
            //?} else {
            /*GlStateManager.popMatrix();
            GlStateManager.color(1, 1, 1, 1);
            *///?}
        }
    }

    public boolean handleMouseWheel(int wheelDelta) {
        if (wheelDelta == 0) {
            return false;
        }
        int effectiveCount = mc.getNetHandler() == null
            ? 0
            : collectPlayers(mc.getNetHandler(), HypixelFeatures.getInstance().getGameSnapshot()).size();
        if (effectiveCount <= maxVisiblePlayers) {
            return false;
        }
        int maxScroll = Math.max(0, effectiveCount - maxVisiblePlayers);
        scrollIndex = MathHelper.clamp_int(scrollIndex + (wheelDelta > 0 ? -1 : 1), 0, maxScroll);
        return true;
    }

    public void resetScroll() {
        scrollIndex = 0;
        maxVisiblePlayers = 1;
    }

    private void drawHeaders(Layout layout, int y, FontRenderer font) {
        int x = 0;
        for (int c = 0; c < layout.definitions.length; c++) {
            String header = layout.headers[c];
            int w = layout.widths[c];
            if (!header.isEmpty()) {
                StatDefinition def = layout.definitions[c];
                int hw = font.getStringWidth(header);
                int drawX;
                if (isCentered(def)) {
                    drawX = x + (w - hw) / 2;
                } else if (isRightAligned(def, c, layout.combineTeamTargetIndex)) {
                    drawX = x + w - CELL_PADDING_X - hw;
                } else {
                    drawX = x + CELL_PADDING_X + (def.style() == StatDefinition.Style.NAME && layout.showHeads ? HEAD_ICON_SIZE + HEAD_TEXT_GAP : 0);
                }
                font.drawStringWithShadow(header, drawX, y, -1);
            }
            x += w + (c < layout.definitions.length - 1 ? layout.gaps[c] : 0);
        }
    }

    private void drawRow(Layout layout, int row, NetworkPlayerInfo info, int baselineY, FontRenderer font) {
        int x = 0;
        String[] rowCells = layout.cells[row];
        for (int c = 0; c < layout.definitions.length; c++) {
            StatDefinition def = layout.definitions[c];
            int w = layout.widths[c];
            int textStartX = x + CELL_PADDING_X;
            int reserved = CELL_PADDING_X * 2;

            if (def.style() == StatDefinition.Style.NAME && layout.showHeads) {
                drawPlayerHead(info, x + CELL_PADDING_X, baselineY + (font.FONT_HEIGHT - HEAD_ICON_SIZE) / 2);
                textStartX += HEAD_ICON_SIZE + HEAD_TEXT_GAP;
                reserved += HEAD_ICON_SIZE + HEAD_TEXT_GAP;
            }

            String value = fitToWidth(rowCells[c], Math.max(1, w - reserved), font);
            if (!value.isEmpty()) {
                int drawX;
                if (isCentered(def)) {
                    drawX = x + (w - font.getStringWidth(value)) / 2;
                } else if (isRightAligned(def, c, layout.combineTeamTargetIndex)) {
                    drawX = x + w - CELL_PADDING_X - font.getStringWidth(value);
                } else {
                    drawX = textStartX;
                }
                font.drawStringWithShadow(value, drawX, baselineY, -1);
            }
            x += w + (c < layout.definitions.length - 1 ? layout.gaps[c] : 0);
        }
    }

    private void drawObjectiveScore(
        Layout layout,
        GuiPlayerTabOverlay vanilla,
        NetworkPlayerInfo info,
        int scoreX,
        int baselineY,
        FontRenderer font
    ) {
        String name = info.getGameProfile().getName();
        //? if ornithe {
        ((PlayerTabOverlayAccessor) vanilla).mellow$drawScoreboardValues(
            layout.objective, baselineY, name, scoreX + 3, layout.tableWidth - 3, info
        );
        //?} else {
        /*if (layout.objective.getRenderType() == IScoreObjectiveCriteria.EnumRenderType.HEARTS) {
            ((PlayerTabOverlayAccessor) vanilla).mellow$drawScoreboardValues(
                layout.objective, baselineY, name, scoreX + 3, layout.tableWidth - 3, info
            );
        } else {
            Scoreboard board = layout.objective.getScoreboard();
            int points = board.entityHasObjective(name, layout.objective)
                ? board.getValueFromObjective(name, layout.objective).getScorePoints()
                : 0;
            String score = "§e" + points;
            font.drawStringWithShadow(score, layout.tableWidth - 3 - font.getStringWidth(score), baselineY, -1);
        }
        *///?}
    }

    private int measureObjectiveWidth(
        ScoreObjective objective,
        List<NetworkPlayerInfo> players,
        boolean hasHealthColumn,
        FontRenderer font
    ) {
        if (objective == null || (TabHealthValueResolver.isHealthObjective(objective) && hasHealthColumn)) {
            return 0;
        }
        if (objective.getRenderType() == IScoreObjectiveCriteria.EnumRenderType.HEARTS) {
            return 90;
        }
        int width = font.getStringWidth(formatHeader(objective.getDisplayName())) + 6;
        Scoreboard board = objective.getScoreboard();
        for (NetworkPlayerInfo info : players) {
            String name = info.getGameProfile().getName();
            if (!board.entityHasObjective(name, objective)) {
                continue;
            }
            String value = Integer.toString(board.getValueFromObjective(name, objective).getScorePoints());
            width = Math.max(width, font.getStringWidth(value) + 6);
        }
        return width;
    }

    private String resolveCellValue(
        StatDefinition def,
        NetworkPlayerInfo info,
        String playerName,
        UUID playerUuid,
        String teamPrefix,
        String teamSuffix,
        String teamColor,
        TabStats stats,
        boolean isNicked,
        String resolvedRealName,
        GameSnapshot snapshot,
        boolean keepTagsInName,
        boolean blacklisted,
        boolean annoylisted,
        List<PlayerTag> visibleTags
    ) {
        switch (def.style()) {
            case HEALTH:
                return TabHealthValueResolver.getFormattedHealth(mc, info);
            case TAGS:
                return buildTagsColumnValue(blacklisted, annoylisted, visibleTags);
            case PING:
                return buildPingValue(info);
            case TEAM:
                return teamPrefix;
            case NAME: {
                String value = resolvedRealName != null && !resolvedRealName.trim().isEmpty()
                    ? "§r" + teamColor + playerName + teamSuffix + " §7(" + resolvedRealName + "§7)"
                    : TabNameFormatter.format(info, teamPrefix, stats == null ? null : stats.getFormattedNameWithRank(),
                        snapshot, config.showRanksInGameTabStats, isNicked);
                if (keepTagsInName) {
                    value = appendNameTags(value, blacklisted, annoylisted, visibleTags);
                }
                return value;
            }
            case BEDWARS_STARS:
            case BADGE: {
                String val = def.value(stats);
                if (val == null || val.isEmpty()) {
                    return isNicked ? getNickLabel() : "";
                }
                if (def.style() == StatDefinition.Style.BEDWARS_STARS) {
                    String formatted = config.showStarsWithBrackets
                        ? (StatFormatting.hasOuterBrackets(val) ? val : "§7[" + val + "§7]")
                        : StatFormatting.stripOuterBrackets(val);
                    return formatted + "§r";
                }
                return val + "§r";
            }
            case BEDWARS_WINSTREAK:
                return buildBedwarsWinstreakValue(stats, isNicked, playerUuid);
            case TITLE: {
                String val = def.value(stats);
                if (isNicked && (val == null || val.isEmpty())) return getNickLabel();
                return val != null && !val.isEmpty() ? val : (isNicked && stats == null ? "-" : "");
            }
            default: {
                String val = def.value(stats);
                return val != null && !val.isEmpty() ? val : (isNicked && stats == null ? "-" : "");
            }
        }
    }

    private ScorePlayerTeam resolveTeam(NetworkPlayerInfo info, String playerName) {
        ScorePlayerTeam team = info.getPlayerTeam();
        if (team != null) {
            return team;
        }
        return mc.theWorld == null || mc.theWorld.getScoreboard() == null
            ? null
            : mc.theWorld.getScoreboard().getPlayersTeam(playerName);
    }

    private List<NetworkPlayerInfo> collectPlayers(NetHandlerPlayClient netHandler, GameSnapshot snapshot) {
        List<NetworkPlayerInfo> sorted = PLAYER_ORDERING.sortedCopy(netHandler.getPlayerInfoMap());
        List<NetworkPlayerInfo> filtered = sorted;
        if (snapshot != null && snapshot.isPregame()) {
            filtered = new ArrayList<>(sorted.size());
            for (NetworkPlayerInfo info : sorted) {
                if (!PlayerUtils.isObfuscatedTabEntry(info)) {
                    filtered.add(info);
                }
            }
        }
        if (VanillaHudTabIntegration.selfAtTop() && mc.thePlayer != null) {
            filtered = new ArrayList<>(filtered);
            UUID self = mc.thePlayer.getUniqueID();
            filtered.sort(Comparator.comparing(info -> !self.equals(info.getGameProfile().getId())));
        }
        int limit = VanillaHudTabIntegration.playerLimit(MAX_TAB_PLAYERS);
        return filtered.size() <= limit ? filtered : new ArrayList<>(filtered.subList(0, limit));
    }

    private void drawPlayerHead(NetworkPlayerInfo info, int x, int y) {
        if (info == null || info.getGameProfile() == null || info.getLocationSkin() == null) {
            return;
        }
        GameProfile profile = info.getGameProfile();
        EntityPlayer entity = mc.theWorld == null ? null : mc.theWorld.getPlayerEntityByUUID(profile.getId());
        boolean upsideDown = entity != null
            && entity.isWearing(EnumPlayerModelParts.CAPE)
            && ("Dinnerbone".equals(profile.getName()) || "Grumm".equals(profile.getName()));
        int vBase = 8 + (upsideDown ? 8 : 0);
        int vSize = 8 * (upsideDown ? -1 : 1);

        mc.getTextureManager().bindTexture(info.getLocationSkin());
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableBlend();
        GlStateManager.enableAlpha();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        Gui.drawScaledCustomSizeModalRect(x, y, 8.0F, (float) vBase, 8, vSize, HEAD_ICON_SIZE, HEAD_ICON_SIZE, 64.0F, 64.0F);
        if (entity != null && entity.isWearing(EnumPlayerModelParts.HAT)) {
            Gui.drawScaledCustomSizeModalRect(x, y, 40.0F, (float) vBase, 8, vSize, HEAD_ICON_SIZE, HEAD_ICON_SIZE, 64.0F, 64.0F);
        }
    }

    private String buildBedwarsWinstreakValue(TabStats stats, boolean isNicked, UUID playerUuid) {
        String raw = stats != null ? stats.value("winstreak") : null;
        String visible = raw != null && !raw.isEmpty() ? raw : (isNicked && stats == null ? "-" : "");
        if (Mellow.config == null
            || !Mellow.config.showHiddenWinstreaks
            || Mellow.auroraWinstreakService == null
            || playerUuid == null
            || !FormattingUtils.isHiddenOrEmptyWinstreakDisplay(visible)) {
            return visible;
        }
        int ws = Mellow.auroraWinstreakService.getMatchWinstreak(UUIDUtils.toCompact(playerUuid));
        return ws < 0 ? visible : FormattingUtils.formatBedwarsWinstreakWithColor(ws);
    }

    private static String buildPingValue(NetworkPlayerInfo info) {
        if (Mellow.config == null || info == null || info.getGameProfile() == null || info.getGameProfile().getId() == null) {
            return "";
        }
        int ping = info.getResponseTime();
        if (ping <= 1 || ping >= 999) return "§7?";
        if (ping < 50) return "§a" + ping;
        if (ping < 100) return "§e" + ping;
        if (ping < 200) return "§6" + ping;
        return "§c" + ping;
    }

    private static String buildTagsColumnValue(boolean blacklisted, boolean annoylisted, List<PlayerTag> visibleTags) {
        if (!blacklisted && !annoylisted && visibleTags.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        if (blacklisted) sb.append("§8[§4BL§8]§r");
        if (annoylisted) {
            if (sb.length() > 0) sb.append(' ');
            sb.append("§8[§3AL§8]§r");
        }
        for (PlayerTag tag : visibleTags) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(tag.getIcon());
        }
        return sb.toString();
    }

    private static String appendNameTags(String value, boolean blacklisted, boolean annoylisted, List<PlayerTag> visibleTags) {
        if (!blacklisted && !annoylisted && visibleTags.isEmpty()) {
            return value == null ? "" : value;
        }
        StringBuilder sb = new StringBuilder(value == null ? "" : value);
        for (PlayerTag tag : visibleTags) {
            sb.append(' ').append(tag.getIcon());
        }
        if (blacklisted) sb.append(" §8[§4LIST§8]");
        if (annoylisted) sb.append(" §8[§3ANNOY§8]");
        return sb.toString();
    }

    private String formatHeader(String label) {
        if (config.extendedTabStatsHeaders == 2 || label == null || label.isEmpty()) return "";
        if (config.extendedTabStatsHeaders == 1) return STRIP_BOLD.matcher(label).replaceAll("") + "§r";
        return "§l" + COLOR_OR_RESET.matcher(label).replaceAll("$1§l") + "§r";
    }

    private static String titleCaseLabel(String label) {
        switch (label) {
            case "TEAM": case "STARS": case "NAME": case "LEVEL": case "WINS":
            case "KILLS": case "BEDS": case "FINALS": case "TAGS": case "PING":
                return label.charAt(0) + label.substring(1).toLowerCase(Locale.ROOT);
            default:
                return label;
        }
    }

    private static int minColumnWidth(StatDefinition def, boolean showHeads, boolean hideTeamHeader) {
        switch (def.style()) {
            case TEAM: return hideTeamHeader ? 10 : 18;
            case NAME: return showHeads ? 70 : 58;
            case BEDWARS_STARS:
            case BADGE: return 22;
            case TAGS: return 20;
            default: return 18;
        }
    }

    private static boolean isCentered(StatDefinition def) {
        return def.style() == StatDefinition.Style.TAGS || def.style() == StatDefinition.Style.PING;
    }

    private static boolean isRightAligned(StatDefinition def, int colIndex, int combineTargetIndex) {
        if (colIndex == combineTargetIndex) return false;
        StatDefinition.Style style = def.style();
        return style != StatDefinition.Style.TEAM && style != StatDefinition.Style.NAME && style != StatDefinition.Style.TAGS;
    }

    private static int indexOfStyle(List<StatDefinition> defs, StatDefinition.Style style) {
        for (int i = 0; i < defs.size(); i++) {
            if (defs.get(i).style() == style) return i;
        }
        return -1;
    }

    private static int findCombineTarget(List<StatDefinition> defs, int teamIdx, boolean preferBadge) {
        for (int i = 0; i < defs.size(); i++) {
            if (i == teamIdx) continue;
            StatDefinition.Style s = defs.get(i).style();
            if (preferBadge ? (s == StatDefinition.Style.BEDWARS_STARS || s == StatDefinition.Style.BADGE)
                            : s == StatDefinition.Style.NAME) {
                return i;
            }
        }
        for (int i = teamIdx + 1; i < defs.size(); i++) {
            if (defs.get(i).style() != StatDefinition.Style.TEAM) return i;
        }
        for (int i = 0; i < defs.size(); i++) {
            if (i != teamIdx && defs.get(i).style() != StatDefinition.Style.TEAM) return i;
        }
        return -1;
    }

    private static String combineTeamValue(String team, String value, boolean stripPadding) {
        if (value == null || value.isEmpty()) {
            return stripPadding ? trimVisibleTrailing(team) : team;
        }
        if (!stripPadding) {
            return team + value;
        }
        String t = trimVisibleTrailing(team);
        String v = trimVisibleLeading(value);
        if (t.isEmpty()) return v;
        if (v.isEmpty()) return t;
        return t + " " + v;
    }

    private static String trimVisibleLeading(String value) {
        StringBuilder prefix = new StringBuilder();
        int i = 0;
        while (i < value.length()) {
            char c = value.charAt(i);
            if (c == '§' && i + 1 < value.length()) {
                prefix.append(c).append(value.charAt(i + 1));
                i += 2;
            } else if (Character.isWhitespace(c)) {
                i++;
            } else {
                break;
            }
        }
        return prefix.append(value, i, value.length()).toString();
    }

    private static String trimVisibleTrailing(String value) {
        int lastVisibleEnd = -1;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '§' && i + 1 < value.length()) {
                i++;
            } else if (!Character.isWhitespace(c)) {
                lastVisibleEnd = i + 1;
            }
        }
        if (lastVisibleEnd < 0) return "";
        StringBuilder suffix = new StringBuilder();
        for (int i = lastVisibleEnd; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '§' && i + 1 < value.length()) {
                suffix.append(c).append(value.charAt(++i));
            }
        }
        return value.substring(0, lastVisibleEnd) + suffix;
    }

    private static String fitToWidth(String value, int width, FontRenderer font) {
        if (value == null || value.isEmpty()) return "";
        if (font.getStringWidth(value) <= width) return value;
        String suffix = "§7...";
        String trimmed = font.trimStringToWidth(value, Math.max(0, width - font.getStringWidth(suffix)));
        return trimmed == null || trimmed.isEmpty() ? "" : trimmed + suffix;
    }

    private boolean hasRowBackgrounds() {
        return config.extendedTabStatsStyle == 0;
    }

    private int getRowStep() {
        return hasRowBackgrounds() ? 12 : ENTRY_HEIGHT;
    }

    private boolean shouldShowHeads() {
        return config != null && config.extendedTabStatsShowHeads && VanillaHudTabIntegration.showHeads();
    }

    private int getTeamColumnMode() {
        if (config == null) return TEAM_MODE_OWN_COLUMN;
        switch (config.extendedTabStatsTeamColumnMode) {
            case 0: return TEAM_MODE_COMBINE_STARS;
            case 2: return TEAM_MODE_HIDE_HEADER;
            case 3: return TEAM_MODE_COMBINE_NAME;
            default: return TEAM_MODE_OWN_COLUMN;
        }
    }

    private static String getNickLabel() {
        return Mellow.config != null && Mellow.config.showNickWithBrackets ? "§5[§lNICK§r§5]§r" : "§5§lNICK§r";
    }

    private static final class PlayerComparator implements Comparator<NetworkPlayerInfo> {
        @Override
        public int compare(NetworkPlayerInfo first, NetworkPlayerInfo second) {
            ScorePlayerTeam t1 = first.getPlayerTeam();
            ScorePlayerTeam t2 = second.getPlayerTeam();
            return ComparisonChain.start()
                .compareTrueFirst(first.getGameType() != WorldSettings.GameType.SPECTATOR,
                    second.getGameType() != WorldSettings.GameType.SPECTATOR)
                .compare(t1 != null ? t1.getRegisteredName() : "", t2 != null ? t2.getRegisteredName() : "")
                .compare(first.getGameProfile().getName(), second.getGameProfile().getName())
                .result();
        }
    }
}
