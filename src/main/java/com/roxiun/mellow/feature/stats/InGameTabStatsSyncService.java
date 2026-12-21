package com.roxiun.mellow.feature.stats;

import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.feature.nicks.NickUtils;
import com.roxiun.mellow.feature.tags.TagPolicy;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.stats.GameDefinition;
import com.roxiun.mellow.util.PlayerUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;

/** Periodically scans visible tab players during live matches and dispatches stats/tag fetches. */
public final class InGameTabStatsSyncService {

    private static final long SCAN_INTERVAL_MS = 1_500L;

    private final Minecraft mc = Minecraft.getMinecraft();
    private final StatsChecker statsChecker;
    private final NickUtils nickUtils;
    private final MellowOneConfig config;
    private final Map<String, TabStats> tabStats;

    private long sessionId = -1L;
    private int lastProvider = Integer.MIN_VALUE;
    private String lastHypixelKey = "";
    private String lastTagSettings = "";
    private boolean lastTabStats;
    private boolean lastPrintStats;
    private boolean lastPrintBlacklistTags;
    private boolean settingsInitialized;

    private boolean inSupportedMatch;
    private long lastScanMillis;
    private volatile GameSnapshot currentSnapshot;
    private GameDefinition<?> statsGame;
    private String statsMode;

    public InGameTabStatsSyncService(
        StatsChecker statsChecker,
        NickUtils nickUtils,
        MellowOneConfig config,
        Map<String, TabStats> tabStats
    ) {
        this.statsChecker = statsChecker;
        this.nickUtils = nickUtils;
        this.config = config;
        this.tabStats = tabStats;
    }

    public void onSnapshotUpdate(GameSnapshot snapshot) {
        if (snapshot != null && sessionId != snapshot.getSessionId()) {
            sessionId = snapshot.getSessionId();
            tabStats.clear();
            resetTracking();
        }
        if (config != null && settingsChanged()) {
            statsChecker.resetLookups();
            tabStats.clear();
            lastScanMillis = 0L;
        }
        // A late API packet may replace a provisional scoreboard selection in the same world.
        if (snapshot != null && (statsGame != snapshot.getStatsGame() || !Objects.equals(statsMode, snapshot.getStatsMode()))) {
            statsGame = snapshot.getStatsGame();
            statsMode = snapshot.getStatsMode();
            statsChecker.resetLookups();
            tabStats.clear();
            lastScanMillis = 0L;
        }

        currentSnapshot = snapshot;
        if (!isSupportedMatch(snapshot)) {
            if (inSupportedMatch) {
                tabStats.clear();
                resetTracking();
            }
            return;
        }

        if (!inSupportedMatch) {
            inSupportedMatch = true;
            lastScanMillis = 0L;
            statsChecker.resetInGameMatchWarningState();
            runScan(true, false);
            return;
        }

        if (System.currentTimeMillis() - lastScanMillis >= SCAN_INTERVAL_MS) {
            runScan(false, false);
        }
    }

    private boolean settingsChanged() {
        boolean changed = !settingsInitialized
            || lastProvider != config.statsProvider
            || lastTabStats != config.tabStats
            || lastPrintStats != config.printStats
            || lastPrintBlacklistTags != config.printBlacklistTags
            || !Objects.equals(lastHypixelKey, config.hypixelApiKey);
        String tagSettings = TagPolicy.settingsKey(config);
        if (!changed && !Objects.equals(lastTagSettings, tagSettings)) {
            changed = true;
        }
        if (changed) {
            settingsInitialized = true;
            lastProvider = config.statsProvider;
            lastHypixelKey = config.hypixelApiKey;
            lastTagSettings = tagSettings;
            lastTabStats = config.tabStats;
            lastPrintStats = config.printStats;
            lastPrintBlacklistTags = config.printBlacklistTags;
        }
        return changed;
    }

    public boolean isSupportedMatch(GameSnapshot snapshot) {
        return StatScopeResolver.isSupportedStatsSession(snapshot);
    }

    public GameSnapshot getCurrentSnapshot() {
        return currentSnapshot;
    }

    private void runScan(boolean clearBeforeFetch, boolean forceRefresh) {
        lastScanMillis = System.currentTimeMillis();
        if (config == null || (!config.tabStats && !config.printStats && !statsChecker.shouldScanForInGameWarnings())) {
            if (clearBeforeFetch) tabStats.clear();
            return;
        }
        List<String> tabPlayers = getTabPlayerNames();
        if (!tabPlayers.isEmpty()) {
            nickUtils.updateNickedPlayers(tabPlayers);
        }
        statsChecker.fetchTabStatsForPlayers(tabPlayers, clearBeforeFetch, forceRefresh);
    }

    private List<String> getTabPlayerNames() {
        if (mc.getNetHandler() == null || mc.getNetHandler().getPlayerInfoMap() == null) {
            return Collections.emptyList();
        }
        Set<String> unique = new LinkedHashSet<>();
        for (NetworkPlayerInfo info : mc.getNetHandler().getPlayerInfoMap()) {
            if (info == null || info.getGameProfile() == null || PlayerUtils.isObfuscatedTabEntry(info)) {
                continue;
            }
            String name = info.getGameProfile().getName();
            if (name != null && !name.trim().isEmpty()) {
                unique.add(name);
            }
        }
        return unique.isEmpty() ? Collections.emptyList() : new ArrayList<>(unique);
    }

    public void forceRefresh() {
        if (currentSnapshot != null && isSupportedMatch(currentSnapshot)) {
            runScan(false, true);
        }
    }

    public void clear() {
        resetTracking();
    }

    private void resetTracking() {
        inSupportedMatch = false;
        lastScanMillis = 0L;
        statsChecker.resetInGameMatchWarningState();
    }
}
