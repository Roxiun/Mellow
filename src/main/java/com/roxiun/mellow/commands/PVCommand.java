package com.roxiun.mellow.commands;

import com.google.gson.JsonObject;
import com.roxiun.mellow.api.hypixel.ProviderId;
import com.roxiun.mellow.api.hypixel.StatsProvider;
import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.cache.ProfileFetchResult;
import com.roxiun.mellow.feature.profileviewer.PVGui;
import com.roxiun.mellow.feature.profileviewer.PvDataParser;
import com.roxiun.mellow.feature.profileviewer.PvSourceData;
import com.roxiun.mellow.feature.stats.StatsFetchFailureFormatter;
import com.roxiun.mellow.net.MainThreadDispatcher;
import com.roxiun.mellow.stats.GameRegistry;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

public final class PVCommand extends MellowCommandBase {

    private final PlayerCache playerCache;

    public PVCommand(PlayerCache playerCache) {
        this.playerCache = playerCache;
    }

    @Override
    public String getCommandName() {
        return "pv";
    }

    @Override
    public List<String> getCommandAliases() {
        return Arrays.asList("profileviewer", "bedwarsprofileviewer", "bwprofileviewer");
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/pv [username]";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length > 1) {
            reply(sender, "§cInvalid usage! Use /pv [username]");
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        String username;
        if (args.length == 0) {
            if (mc == null || mc.thePlayer == null) {
                reply(sender, "§cInvalid usage! Use /pv <username>");
                return;
            }
            username = mc.thePlayer.getName();
        } else {
            username = args[0];
        }

        reply(sender, "§r§7Fetching profile for " + username + "...");
        runAsync(() -> {
            ProfileFetchResult result = playerCache.getProfileResult(username);
            PlayerProfile profile = result.getProfile();
            if (profile == null || profile.getStats(GameRegistry.BEDWARS) == null) {
                replyAsync(sender, "§cFailed to fetch profile for: §r" + username
                    + "§c (" + StatsFetchFailureFormatter.describe(result) + ")");
                return;
            }
            JsonObject rawJson = playerCache.fetchRawJson(username);
            StatsProvider selectedProvider = playerCache.getSelectedProvider();
            ProviderId providerId = selectedProvider == null
                ? ProviderId.HYPIXEL_PUBLIC
                : selectedProvider.getProviderId();
            PvSourceData parsed = PvDataParser.parse(rawJson, providerId);

            MainThreadDispatcher.run(() ->
                Minecraft.getMinecraft().displayGuiScreen(new PVGui(profile, parsed, providerId, playerCache))
            );
        });
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return completeFirstArgPlayers(args);
    }
}
