package com.roxiun.mellow.commands;

import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.cache.ProfileFetchResult;
import com.roxiun.mellow.feature.stats.StatsFetchFailureFormatter;
import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.stats.SkywarsPlayer;
import com.roxiun.mellow.stats.StatScope;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

public final class SkywarsCommand extends MellowCommandBase {

    private final PlayerCache playerCache;

    public SkywarsCommand(PlayerCache playerCache) {
        this.playerCache = playerCache;
    }

    @Override
    public String getCommandName() {
        return "sw";
    }

    @Override
    public List<String> getCommandAliases() {
        return Arrays.asList("skywars");
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/sw <username>";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length != 1) {
            reply(sender, "§cInvalid usage! Use /sw <username>");
            return;
        }
        String username = args[0];
        reply(sender, "§r§7Fetching SkyWars stats for " + username + "...");

        runAsync(() -> {
            ProfileFetchResult result = playerCache.getScopedProfileResult(username, StatScope.SKYWARS, true, true);
            PlayerProfile profile = result.getProfile();
            SkywarsPlayer sw = profile == null ? null : profile.getStats(GameRegistry.SKYWARS);
            if (sw == null) {
                replyAsync(sender, "§cFailed to fetch SkyWars stats for: §r" + username
                    + "§c (" + StatsFetchFailureFormatter.describe(result) + ")");
                if (profile != null && !profile.getTags().messages(true).isEmpty()) {
                    replyLinesAsync(sender, profile.getTags().messages(true));
                }
                return;
            }

            List<String> lines = new ArrayList<>();
            lines.add(sw.getLevelFormatted() + " §r" + sw.getFormattedNameWithRank());
            lines.add("§rKDR: " + sw.getFormattedKdrWithColor());
            lines.add("§rWLR: " + sw.getFormattedWlrWithColor());
            lines.add("§rWins: " + sw.getFormattedWinsWithColor());
            lines.add("§rKills: " + sw.getFormattedKillsWithColor());
            lines.addAll(profile.getTags().messages(true));
            replyLinesAsync(sender, lines);
        });
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return completeFirstArgPlayers(args);
    }
}
