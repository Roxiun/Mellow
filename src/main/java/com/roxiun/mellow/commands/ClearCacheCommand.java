package com.roxiun.mellow.commands;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.cache.TabStats;
import java.util.Map;
import net.minecraft.command.ICommandSender;

public final class ClearCacheCommand extends MellowCommandBase {

    private final PlayerCache playerCache;
    private final Map<String, TabStats> tabStats;

    public ClearCacheCommand(PlayerCache playerCache, Map<String, TabStats> tabStats) {
        this.playerCache = playerCache;
        this.tabStats = tabStats;
    }

    @Override
    public String getCommandName() {
        return "clearcache";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/clearcache";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        playerCache.clearCache();
        tabStats.clear();
        if (Mellow.partyBlacklistWarningService != null) {
            Mellow.partyBlacklistWarningService.reset();
        }
        if (Mellow.inGameTabStatsSyncService != null) {
            Mellow.inGameTabStatsSyncService.clear();
        }
        reply(sender, "§aAll caches have been cleared.");
    }
}
