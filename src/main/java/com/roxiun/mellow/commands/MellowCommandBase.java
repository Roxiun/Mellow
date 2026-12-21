package com.roxiun.mellow.commands;

import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.net.MainThreadDispatcher;
import com.roxiun.mellow.util.ChatUtils;
import com.roxiun.mellow.util.PlayerUtils;
import java.util.List;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

/** Shared base for all client-side Mellow commands (permission level 0, null-safe completion, async helpers). */
public abstract class MellowCommandBase extends CommandBase {

    @Override
    public final int getRequiredPermissionLevel() {
        return 0;
    }

    protected static void reply(ICommandSender sender, String message) {
        ChatUtils.sendCommandMessage(sender, message);
    }

    protected static void replyAsync(ICommandSender sender, String message) {
        MainThreadDispatcher.run(() -> ChatUtils.sendCommandMessage(sender, message));
    }

    protected static void replyLinesAsync(ICommandSender sender, List<String> lines) {
        MainThreadDispatcher.run(() -> ChatUtils.sendMultilineCommandMessage(sender, lines));
    }

    protected static void runAsync(Runnable task) {
        AsyncExecutor.getInstance().command(task);
    }

    protected static List<String> completeOnlinePlayers(String[] args) {
        List<String> names = PlayerUtils.getOnlinePlayerNames();
        return names.isEmpty() ? null : getListOfStringsMatchingLastWord(args, names);
    }

    protected static List<String> completeFirstArgPlayers(String[] args) {
        return args.length == 1 ? completeOnlinePlayers(args) : null;
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return null;
    }
}
