package com.roxiun.mellow.commands;

import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.cache.ProfileFetchResult;
import com.roxiun.mellow.feature.stats.StatsFetchFailureFormatter;
import com.roxiun.mellow.lists.PlayerListEntry;
import com.roxiun.mellow.lists.PlayerListStore;
import com.roxiun.mellow.stats.BedwarsPlayer;
import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.stats.StatScope;
import com.roxiun.mellow.util.FormattingUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

public final class BedwarsCommand extends MellowCommandBase {

    private final PlayerCache playerCache;
    private final PlayerListStore blacklistStore;

    public BedwarsCommand(PlayerCache playerCache, PlayerListStore blacklistStore) {
        this.playerCache = playerCache;
        this.blacklistStore = blacklistStore;
    }

    @Override
    public String getCommandName() {
        return "bw";
    }

    @Override
    public List<String> getCommandAliases() {
        return Arrays.asList("bedwars");
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/bw <username>";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length != 1) {
            reply(sender, "§cInvalid usage! Use /bw <username>");
            return;
        }
        String username = args[0];
        reply(sender, "§r§7Fetching stats for " + username + "...");

        runAsync(() -> {
            ProfileFetchResult result = playerCache.getScopedProfileResult(username, StatScope.BEDWARS, true, true);
            PlayerProfile profile = result.getProfile();
            BedwarsPlayer bw = profile == null ? null : profile.getStats(GameRegistry.BEDWARS);
            if (bw == null) {
                replyAsync(sender, "§cFailed to fetch stats for: §r" + username
                    + "§c (" + StatsFetchFailureFormatter.describe(result) + ")");
                if (profile != null) {
                    List<String> extra = new ArrayList<>(profile.getTags().messages());
                    appendLocalBlacklist(extra, profile);
                    if (!extra.isEmpty()) {
                        replyLinesAsync(sender, extra);
                    }
                }
                return;
            }

            List<String> lines = new ArrayList<>();
            lines.add(bw.getStars() + " §r" + bw.getFormattedNameWithRank());
            lines.add("§rFKDR: " + bw.getFormattedFkdrWithColor());
            lines.add("§rWinstreak: " + (bw.hasWinstreakData()
                ? FormattingUtils.formatWinstreak(String.valueOf(bw.getWinstreak()))
                : "§7?"));
            lines.add("§rWLR: " + bw.getFormattedWLRWithColor());
            lines.add("§rBBLR: " + bw.getFormattedBBLRWithColor());
            lines.add("§rWins: " + bw.getFormattedWinsWithColor());
            lines.add("§rBeds: " + bw.getFormattedBedsWithColor());
            lines.add("§rFinals: " + bw.getFormattedFinalsWithColor());
            lines.addAll(profile.getTags().messages());
            appendLocalBlacklist(lines, profile);
            replyLinesAsync(sender, lines);
        });
    }

    private void appendLocalBlacklist(List<String> lines, PlayerProfile profile) {
        if (blacklistStore == null || profile == null) {
            return;
        }
        UUID uuid = UUIDUtils.tryFromString(profile.getUuid());
        if (uuid != null && blacklistStore.contains(uuid)) {
            lines.add(PlayerListEntry.formatLocalBlacklistWarning(blacklistStore.get(uuid)));
        }
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return completeFirstArgPlayers(args);
    }
}
