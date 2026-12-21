package com.roxiun.mellow.commands;

import com.roxiun.mellow.api.hypixel.PlayerStatusService;
import com.roxiun.mellow.api.mojang.MojangApi;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.util.PlayerUtils;
import java.util.List;
import java.util.UUID;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

public final class StatusCommand extends MellowCommandBase {

    private final MojangApi mojangApi;
    private final MellowOneConfig config;
    private final PlayerStatusService statusService;

    public StatusCommand(MojangApi mojangApi, MellowOneConfig config, PlayerStatusService statusService) {
        this.mojangApi = mojangApi;
        this.config = config;
        this.statusService = statusService;
    }

    @Override
    public String getCommandName() {
        return "mstatus";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/mstatus <username>";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length != 1) {
            reply(sender, "§cInvalid usage! Use /mstatus <username>");
            return;
        }
        if (!statusService.canQuery(config)) {
            reply(
                sender,
                "§cSet a Hypixel or Luna API key, or select Smart Keyless, Bordic or Bedlify as your Stats Provider in OneConfig first."
            );
            return;
        }
        String username = args[0];
        UUID tabUuid = PlayerUtils.getTrustedTabUuid(username);
        reply(sender, "§7Fetching status for §f" + username + "§7...");

        runAsync(() -> {
            UUID uuid = tabUuid != null ? tabUuid : PlayerUtils.resolveLookupUuid(username, mojangApi);
            if (uuid == null) {
                replyAsync(sender, "§cPlayer not found: §r" + username);
                return;
            }
            List<String> lines = statusService.fetchStatusLines(username, uuid, config);
            replyLinesAsync(sender, lines);
        });
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return completeFirstArgPlayers(args);
    }
}
