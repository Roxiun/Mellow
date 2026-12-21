package com.roxiun.mellow.commands;

import com.roxiun.mellow.feature.nicks.NickUtils;
import com.roxiun.mellow.util.FormattingUtils;
import com.roxiun.mellow.util.SkinUtils;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

public final class SkinDenickCommand extends MellowCommandBase {

    private final NickUtils nickUtils;

    public SkinDenickCommand(NickUtils nickUtils) {
        this.nickUtils = nickUtils;
    }

    @Override
    public String getCommandName() {
        return "skindenick";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/skindenick <player>";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length != 1) {
            reply(sender, "§cUsage: " + getCommandUsage(sender));
            return;
        }
        String playerName = args[0];
        NetHandlerPlayClient netHandler = Minecraft.getMinecraft().getNetHandler();
        NetworkPlayerInfo playerInfo = null;
        if (netHandler != null) {
            playerInfo = netHandler.getPlayerInfo(playerName);
            if (playerInfo == null) {
                for (NetworkPlayerInfo info : netHandler.getPlayerInfoMap()) {
                    if (info.getGameProfile() != null && playerName.equalsIgnoreCase(info.getGameProfile().getName())) {
                        playerInfo = info;
                        break;
                    }
                }
            }
        }
        if (playerInfo == null) {
            reply(sender, "§cPlayer not found: " + playerName);
            return;
        }

        String realName = SkinUtils.getRealName(playerInfo);
        if (realName != null && !realName.equalsIgnoreCase(playerName)) {
            nickUtils.resolveNick(playerInfo.getGameProfile().getName(), realName, NickUtils.ResolutionSource.SKIN, false);
            reply(sender, FormattingUtils.formatNickedPlayerName(playerName) + " §d> §a" + realName);
        } else {
            reply(sender, "§cCould not retrieve the real name for " + playerName + ". They might be using a default skin.");
        }
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return completeFirstArgPlayers(args);
    }
}
