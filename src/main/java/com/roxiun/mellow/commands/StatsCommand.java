package com.roxiun.mellow.commands;

import com.roxiun.mellow.cache.PlayerCache;
import com.roxiun.mellow.cache.PlayerProfile;
import com.roxiun.mellow.cache.ProfileFetchResult;
import com.roxiun.mellow.cache.TabStats;
import com.roxiun.mellow.feature.stats.StatsFetchFailureFormatter;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.stats.GameDefinition;
import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.stats.StatDefinition;
import com.roxiun.mellow.stats.StatsSelection;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

/** Shared stats query command for any game registered in GameRegistry. */
public final class StatsCommand extends MellowCommandBase {

    private final PlayerCache cache;

    public StatsCommand(PlayerCache cache) {
        this.cache = cache;
    }

    @Override
    public String getCommandName() {
        return "mellowstats";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/mellowstats <player> [game|auto] [mode]";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length < 1 || args.length > 3) {
            reply(sender, "§cUsage: " + getCommandUsage(sender));
            return;
        }
        StatsSelection detected = GameRegistry.detect(HypixelFeatures.getInstance().getGameSnapshot());
        GameDefinition<?> game = args.length == 1 || "auto".equalsIgnoreCase(args[1])
            ? (detected == null ? GameRegistry.BEDWARS : detected.game())
            : GameRegistry.find(args[1]);
        if (game == null) {
            reply(sender, "§cUnknown game. Use tab completion to see supported games.");
            return;
        }
        String mode = args.length == 3
            ? args[2]
            : (detected != null && detected.game() == game ? detected.mode() : "overall");
        final StatsSelection selection;
        try {
            selection = new StatsSelection(game, mode);
        } catch (IllegalArgumentException e) {
            reply(sender, "§cUnknown mode. Use tab completion to choose one.");
            return;
        }

        String username = args[0];
        runAsync(() -> {
            ProfileFetchResult result = cache.getSelectedProfileResult(username, selection, true, true);
            PlayerProfile profile = result.getProfile();
            if (profile == null || !profile.hasStats(selection.game().scope())) {
                replyAsync(sender, "§cFailed to fetch stats for: §r" + username
                    + "§c (" + StatsFetchFailureFormatter.describe(result) + ")");
                if (profile != null && !profile.getTags().messages(true).isEmpty()) {
                    replyLinesAsync(sender, profile.getTags().messages(true));
                }
                return;
            }
            TabStats stats = profile.getTabStats(selection.game().scope());
            List<String> lines = new ArrayList<>();
            lines.add(stats.getFormattedNameWithRank() + " §7| " + selection.game().displayName()
                + " · " + selection.game().modeLabel(selection.mode()));
            for (StatDefinition stat : selection.game().columns()) {
                switch (stat.style()) {
                    case VALUE:
                    case BADGE:
                    case TITLE:
                    case BEDWARS_STARS:
                    case BEDWARS_WINSTREAK:
                        String value = stat.value(stats);
                        lines.add("§r" + stat.option() + ": " + (value == null || value.isEmpty() ? "§7—" : value));
                        break;
                    default:
                        break;
                }
            }
            lines.addAll(profile.getTags().messages(true));
            replyLinesAsync(sender, lines);
        });
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        if (args.length == 1) {
            return completeOnlinePlayers(args);
        }
        if (args.length == 2) {
            List<String> games = new ArrayList<>();
            games.add("auto");
            for (GameDefinition<?> game : GameRegistry.all()) {
                games.add(game.id());
            }
            return getListOfStringsMatchingLastWord(args, games);
        }
        if (args.length == 3) {
            GameDefinition<?> game = GameRegistry.find(args[1]);
            if (game == null && "auto".equalsIgnoreCase(args[1])) {
                StatsSelection detected = GameRegistry.detect(HypixelFeatures.getInstance().getGameSnapshot());
                game = detected == null ? GameRegistry.BEDWARS : detected.game();
            }
            if (game != null) {
                return getListOfStringsMatchingLastWord(args, game.modes());
            }
        }
        return null;
    }
}
