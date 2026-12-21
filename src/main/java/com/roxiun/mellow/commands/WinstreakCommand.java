package com.roxiun.mellow.commands;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.cache.ProfileFetchResult;
import com.roxiun.mellow.feature.stats.StatsFetchFailureFormatter;
import com.roxiun.mellow.stats.BedwarsPlayer;
import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.stats.StatScope;
import com.roxiun.mellow.util.FormattingUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

public final class WinstreakCommand extends MellowCommandBase {

    private final PlayerCache playerCache;

    public WinstreakCommand(PlayerCache playerCache) {
        this.playerCache = playerCache;
    }

    @Override
    public String getCommandName() {
        return "winstreak";
    }

    @Override
    public List<String> getCommandAliases() {
        return Arrays.asList("ws");
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/winstreak <username>";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length != 1) {
            reply(sender, "§cInvalid usage! Use /winstreak <username>");
            return;
        }
        String username = args[0];
        reply(sender, "§7Fetching winstreak for §f" + username + "§7...");

        runAsync(() -> {
            ProfileFetchResult result = playerCache.getScopedProfileResult(username, StatScope.BEDWARS, true, false);
            PlayerProfile profile = result.getProfile();
            BedwarsPlayer bw = profile == null ? null : profile.getStats(GameRegistry.BEDWARS);
            if (bw == null) {
                replyAsync(sender, "§cFailed to fetch stats for: §r" + username
                    + "§c (" + StatsFetchFailureFormatter.describe(result) + ")");
                return;
            }
            String display = resolveWinstreakDisplay(sender, profile, bw);
            replyAsync(sender, bw.getStars() + " §r" + bw.getFormattedNameWithRank() + " §7| §fWinstreak: " + display);
        });
    }

    private String resolveWinstreakDisplay(ICommandSender sender, PlayerProfile profile, BedwarsPlayer bw) {
        String visible = bw.getFormattedWinstreakWithColor();
        if (bw.hasWinstreakData() && !FormattingUtils.isHiddenOrEmptyWinstreakDisplay(visible)) {
            return visible + " §7(Hypixel)";
        }
        if (Mellow.auroraWinstreakService == null) {
            return visible == null || visible.isEmpty() ? "§7N/A" : visible;
        }
        UUID uuid = UUIDUtils.tryFromString(profile.getUuid());
        if (uuid == null) {
            return visible == null || visible.isEmpty() ? "§7N/A" : visible;
        }
        try {
            int auroraWs = Mellow.auroraWinstreakService.getOrFetch(UUIDUtils.toCompact(uuid));
            if (auroraWs >= 0) {
                return FormattingUtils.formatBedwarsWinstreakWithColor(auroraWs) + " §7(Aurora)";
            }
        } catch (Exception e) {
            String detail = e.getMessage() == null ? "unknown" : e.getMessage();
            replyAsync(sender, "§cAurora fetch error: §6" + detail);
        }
        return visible == null || visible.isEmpty() ? "§7N/A" : visible;
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return completeFirstArgPlayers(args);
    }
}
