package com.roxiun.mellow.commands;

import com.roxiun.mellow.api.mojang.MojangApi;
import com.roxiun.mellow.api.mojang.NameHistoryService;
import com.roxiun.mellow.util.PlayerUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

public final class NameHistoryCommand extends MellowCommandBase {

    private final MojangApi mojangApi;
    private final NameHistoryService historyService;

    public NameHistoryCommand(MojangApi mojangApi, NameHistoryService historyService) {
        this.mojangApi = mojangApi;
        this.historyService = historyService;
    }

    @Override
    public String getCommandName() {
        return "namehistory";
    }

    @Override
    public List<String> getCommandAliases() {
        return Arrays.asList("nameh", "names", "nh");
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/namehistory <username>";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length != 1) {
            reply(sender, "§cInvalid usage! Use /namehistory <username>");
            return;
        }
        String username = args[0];
        UUID tabUuid = PlayerUtils.getTrustedTabUuid(username);
        reply(sender, "§7Fetching name history for §f" + username + "§7...");

        runAsync(() -> {
            UUID uuid = tabUuid != null ? tabUuid : PlayerUtils.resolveLookupUuid(username, mojangApi);
            if (uuid == null) {
                replyAsync(sender, "§cPlayer not found: §r" + username);
                return;
            }
            List<NameHistoryService.NameEntry> entries = historyService.getMergedHistory(uuid);
            List<String> lines = new ArrayList<>();
            lines.add("§f" + username + " §7- Name History");
            if (entries.isEmpty()) {
                lines.add("§7No name history found.");
            } else {
                for (NameHistoryService.NameEntry entry : entries) {
                    if (entry.date != null && !entry.date.isEmpty()) {
                        lines.add("§f" + entry.name + " §7(since " + NameHistoryService.formatDate(entry.date) + ")");
                    } else {
                        lines.add("§f" + entry.name + " §7(original)");
                    }
                }
            }
            replyLinesAsync(sender, lines);
        });
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return completeFirstArgPlayers(args);
    }
}
