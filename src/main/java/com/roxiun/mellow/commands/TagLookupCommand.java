package com.roxiun.mellow.commands;

import com.roxiun.mellow.api.tags.CoralApi;
import com.roxiun.mellow.api.tags.PlayerTag;
import com.roxiun.mellow.api.tags.TagReport;
import com.roxiun.mellow.api.tags.XadiaApi;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.util.PlayerUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

/** Parameterized tag lookup command for /coral and /xadia; hits UUID cache when player is online. */
public final class TagLookupCommand extends MellowCommandBase {

    @FunctionalInterface
    public interface TagFetcher {
        List<PlayerTag> fetch(String uuid, String username) throws IOException;
    }

    private final String commandName;
    private final List<String> aliases;
    private final String providerLabel;
    private final TagFetcher fetcher;

    public TagLookupCommand(String commandName, List<String> aliases, String providerLabel, TagFetcher fetcher) {
        this.commandName = commandName;
        this.aliases = aliases;
        this.providerLabel = providerLabel;
        this.fetcher = fetcher;
    }

    public static TagLookupCommand coral(CoralApi api, MellowOneConfig config) {
        return new TagLookupCommand(
            "coral",
            Arrays.asList("urchin", "murchin"),
            "Coral",
            (uuid, name) -> api.fetchTags(uuid, name, config.getCoralApiKey())
        );
    }

    public static TagLookupCommand xadia(XadiaApi api, MellowOneConfig config) {
        return new TagLookupCommand(
            "xadia",
            Arrays.asList("mxadia"),
            "Xadia",
            (uuid, name) -> api.fetchTags(uuid, name, config.xadiaKey, config.xadiaVerifiedOnly)
        );
    }

    @Override
    public String getCommandName() {
        return commandName;
    }

    @Override
    public List<String> getCommandAliases() {
        return aliases;
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/" + commandName + " <username>";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length != 1) {
            reply(sender, "§cInvalid usage! Use /" + commandName + " <username>");
            return;
        }
        String username = args[0];
        UUID tabUuid = PlayerUtils.getTrustedTabUuid(username);
        String compactUuid = tabUuid == null ? null : UUIDUtils.toCompact(tabUuid);

        runAsync(() -> {
            try {
                List<PlayerTag> tags = fetcher.fetch(compactUuid, username);
                if (tags == null || tags.isEmpty()) {
                    replyAsync(sender, "§aNo " + providerLabel + " tags found for: §r" + username);
                } else {
                    String formatted = new TagReport(tags, Collections.emptyMap()).text(providerLabel);
                    replyAsync(sender, "§c" + username + " is tagged for: " + formatted);
                }
            } catch (IOException e) {
                replyAsync(sender, "§cCould not fetch " + providerLabel + " tags for " + username + ": " + e.getMessage());
            }
        });
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return completeFirstArgPlayers(args);
    }
}
