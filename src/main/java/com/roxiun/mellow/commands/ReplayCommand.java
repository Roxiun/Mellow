package com.roxiun.mellow.commands;

import com.roxiun.mellow.feature.replay.ReplayData;
import com.roxiun.mellow.feature.replay.ReplayManager;
import com.roxiun.mellow.util.ChatUtils;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

public final class ReplayCommand extends MellowCommandBase {

    private final ReplayManager replayManager;

    public ReplayCommand(ReplayManager replayManager) {
        this.replayManager = replayManager;
    }

    @Override
    public String getCommandName() {
        return "mreplay";
    }

    @Override
    public List<String> getCommandAliases() {
        return Collections.singletonList("mellowreplay");
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/mreplay [list|open|info|delete|tp]";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 0 || (args.length == 1 && args[0].trim().isEmpty())) {
            replayManager.openReplayBrowser();
            return;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "list":
                replayManager.sendReplayList(sender);
                return;
            case "open": {
                if (!requireArg(sender, args, 1, "/mreplay open <id|index>")) return;
                ReplayData.CatalogEntry entry = replayManager.resolveReplayEntry(args[1]);
                if (entry == null) {
                    reply(sender, "§cReplay not found: §f" + args[1]);
                    return;
                }
                if (replayManager.openReplay(entry.getMetadata().getReplayId())) {
                    reply(sender, "§7Opening replay §f" + args[1] + "§7.");
                } else {
                    reply(sender, "§cFailed to open replay: §f" + entry.getMetadata().getReplayId());
                }
                return;
            }
            case "info": {
                if (!requireArg(sender, args, 1, "/mreplay info <id|index>")) return;
                ReplayData.CatalogEntry entry = replayManager.resolveReplayEntry(args[1]);
                if (entry == null) {
                    reply(sender, "§cReplay not found: §f" + args[1]);
                    return;
                }
                sendInfo(sender, entry.getMetadata());
                return;
            }
            case "delete":
                if (!requireArg(sender, args, 1, "/mreplay delete <id|index>")) return;
                reply(sender, replayManager.deleteReplay(args[1])
                    ? "§7Deleted replay §f" + args[1] + "§7."
                    : "§cReplay not found: §f" + args[1]);
                return;
            case "tp":
            case "spectate":
                if (!requireArg(sender, args, 1, "/mreplay tp <player>")) return;
                if (!replayManager.teleportToPlayer(args[1])) {
                    reply(sender, "§cReplay player not available: §f" + args[1]);
                }
                return;
            default:
                reply(sender, "§cUsage: " + getCommandUsage(sender));
        }
    }

    private static void sendInfo(ICommandSender sender, ReplayData.Metadata metadata) {
        ChatUtils.sendMultilineCommandMessage(sender, Arrays.asList(
            "§d§lReplay Info",
            "§7Id: §f" + metadata.getReplayId(),
            "§7Map: §f" + safe(metadata.getMap()),
            "§7Mode: §f" + safe(metadata.getMode()),
            "§7Duration: §f" + Math.max(0, metadata.getDurationMs() / 1000) + "s",
            "§7Packets: §f" + metadata.getPacketCount()
        ));
    }

    private static boolean requireArg(ICommandSender sender, String[] args, int index, String usage) {
        if (args.length <= index) {
            reply(sender, "§cUsage: " + usage);
            return false;
        }
        return true;
    }

    private static String safe(String value) {
        return value == null || value.trim().isEmpty() ? "Unknown" : value;
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return args.length == 1
            ? getListOfStringsMatchingLastWord(args, "list", "open", "info", "delete", "tp")
            : null;
    }
}
