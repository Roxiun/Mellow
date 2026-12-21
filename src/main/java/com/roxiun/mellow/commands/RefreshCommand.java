package com.roxiun.mellow.commands;

import com.roxiun.mellow.feature.stats.InGameTabStatsSyncService;
import com.roxiun.mellow.gamestate.GameSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.command.ICommandSender;

public final class RefreshCommand extends MellowCommandBase {

    private final InGameTabStatsSyncService syncService;

    public RefreshCommand(InGameTabStatsSyncService syncService) {
        this.syncService = syncService;
    }

    @Override
    public String getCommandName() {
        return "refresh";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/refresh";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        GameSnapshot snapshot = syncService.getCurrentSnapshot();
        if (snapshot == null || !syncService.isSupportedMatch(snapshot)) {
            reply(sender, "§c/refresh can only be used during a supported live match.");
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer != null) {
            mc.thePlayer.sendChatMessage("/who");
        }
        syncService.forceRefresh();
        reply(sender, "§aRefreshing stats for all visible players...");
    }
}
