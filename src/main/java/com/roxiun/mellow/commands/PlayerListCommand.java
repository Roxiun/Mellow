package com.roxiun.mellow.commands;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.api.mojang.MojangApi;
import com.roxiun.mellow.lists.PlayerListEntry;
import com.roxiun.mellow.lists.PlayerListStore;
import com.roxiun.mellow.net.MainThreadDispatcher;
import com.roxiun.mellow.util.PlayerUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.command.ICommandSender;
import net.minecraft.event.ClickEvent;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatStyle;

/** Parameterized command managing any local PlayerListStore (/blacklist, /annoylist, /tagignore). */
public final class PlayerListCommand extends MellowCommandBase {

    private static final int PAGE_SIZE = 10;
    private static final String[] PAGE_SUGGESTIONS = { "1", "2", "3", "4", "5", "6", "7", "8", "9", "10" };

    private final PlayerListStore store;
    private final MojangApi mojangApi;
    private final String commandName;
    private final List<String> aliases;
    private final String listTitle;
    private final boolean blockNickedOnAdd;

    public PlayerListCommand(
        PlayerListStore store,
        MojangApi mojangApi,
        String commandName,
        List<String> aliases,
        String listTitle,
        boolean blockNickedOnAdd
    ) {
        this.store = store;
        this.mojangApi = mojangApi;
        this.commandName = commandName;
        this.aliases = aliases;
        this.listTitle = listTitle;
        this.blockNickedOnAdd = blockNickedOnAdd;
    }

    public static PlayerListCommand blacklist(PlayerListStore store, MojangApi mojangApi) {
        return new PlayerListCommand(
            store, mojangApi, "blacklist", Arrays.asList("bl", "mblacklist"), "Blacklisted players", true
        );
    }

    public static PlayerListCommand annoylist(PlayerListStore store, MojangApi mojangApi) {
        return new PlayerListCommand(
            store, mojangApi, "annoylist", Arrays.asList("annoy"), "Annoy listed players", false
        );
    }

    public static PlayerListCommand tagIgnore(PlayerListStore store, MojangApi mojangApi) {
        return new PlayerListCommand(
            store, mojangApi, "tagignore", Arrays.asList("tignore"), "Tag-ignored players", false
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
        return "/" + commandName + " <add | remove | list | import>";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length < 1) {
            reply(sender, "§cInvalid usage! Use " + getCommandUsage(sender));
            return;
        }

        String sub = args[0].toLowerCase(java.util.Locale.ROOT);
        switch (sub) {
            case "list":
                handleList(sender, args);
                return;
            case "import":
                handleImport(sender, args);
                return;
            case "add":
                handleAdd(sender, args);
                return;
            case "remove":
                handleRemove(sender, args);
                return;
            default:
                reply(sender, "§cInvalid subcommand! Use 'add', 'remove', 'list', or 'import'.");
        }
    }

    private void handleList(ICommandSender sender, String[] args) {
        Map<UUID, PlayerListEntry> entries = store.entries();
        if (entries.isEmpty()) {
            reply(sender, "§aThe " + store.getLabel() + " is empty.");
            return;
        }
        int page = 1;
        if (args.length > 1) {
            try {
                page = Math.max(1, Integer.parseInt(args[1]));
            } catch (NumberFormatException e) {
                reply(sender, "§cInvalid page number. Using page 1.");
            }
        }
        List<Map.Entry<UUID, PlayerListEntry>> list = new ArrayList<>(entries.entrySet());
        int totalPages = (list.size() + PAGE_SIZE - 1) / PAGE_SIZE;
        page = Math.min(page, totalPages);

        int start = (page - 1) * PAGE_SIZE;
        int end = Math.min(start + PAGE_SIZE, list.size());

        reply(sender, "§a" + listTitle + " (Page " + page + "/" + totalPages + "):");
        for (int i = start; i < end; i++) {
            Map.Entry<UUID, PlayerListEntry> entry = list.get(i);
            PlayerListEntry player = entry.getValue();
            ChatComponentText line = new ChatComponentText("§r- " + player.getName() + ": " + player.getReason());
            line.appendSibling(
                new ChatComponentText(" §c[Remove]").setChatStyle(
                    new ChatStyle().setChatClickEvent(
                        new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/" + commandName + " remove " + entry.getKey())
                    )
                )
            );
            sender.addChatMessage(line);
        }
        if (totalPages > 1) {
            String nav = "§7Use §f/" + commandName + " list <page>§7 to navigate";
            if (page < totalPages) {
                nav += " (Next: §f/" + commandName + " list " + (page + 1) + "§7)";
            }
            reply(sender, nav);
        }
    }

    private void handleImport(ICommandSender sender, String[] args) {
        if (args.length < 2) {
            reply(sender, "§cUsage: /" + commandName + " import <filename>");
            return;
        }
        String filename = args[1];
        File raw = new File(filename);
        File syncFile = raw.isAbsolute()
            ? raw
            : new File(new File(Minecraft.getMinecraft().mcDataDir, "config/mellow"), filename);

        reply(sender, "§eImporting " + store.getLabel() + " from: " + syncFile.getAbsolutePath());
        runAsync(() -> {
            if (!syncFile.isFile()) {
                replyAsync(sender, "§cFile not found: " + syncFile.getAbsolutePath());
                return;
            }
            int added = store.importExternalFile(syncFile);
            replyAsync(
                sender,
                added > 0
                    ? "§aSuccessfully imported! Added " + added + " new entries from " + filename
                    : "§eImport completed! No new entries found in " + filename
            );
        });
    }

    private void handleAdd(ICommandSender sender, String[] args) {
        if (args.length < 2) {
            reply(sender, "§cUsage: /" + commandName + " add <player> [reason]");
            return;
        }
        String playerName = args[1];
        String reason = args.length > 2
            ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)).trim()
            : "";
        if (reason.isEmpty()) {
            reason = "(none)";
        }
        // Resolve trusted v4 tab UUID on the client thread before hopping async (never persist fake nick UUIDs).
        final UUID tabUuid = PlayerUtils.getTrustedTabUuid(playerName);
        final String finalReason = reason;
        runAsync(() -> {
            UUID uuid = tabUuid != null ? tabUuid : resolveFromMojang(playerName);
            if (uuid == null) {
                replyAsync(sender, "§cCould not find player: " + playerName);
                return;
            }
            boolean added = store.add(uuid, playerName, finalReason);
            if (added) {
                MainThreadDispatcher.run(() -> {
                    reply(sender, "§aAdded " + playerName + " to the " + store.getLabel() + ".");
                    if (blockNickedOnAdd) {
                        maybeAlsoBlockNickedPlayer(sender, playerName);
                    }
                });
            } else {
                PlayerListEntry existing = store.get(uuid);
                String existingReason = existing == null ? "(unknown)" : existing.getReason();
                MainThreadDispatcher.run(() -> {
                    reply(sender, "§c" + playerName + " is already on the " + store.getLabel() + " for reason: " + existingReason);
                    if (blockNickedOnAdd) {
                        maybeAlsoBlockNickedPlayer(sender, playerName);
                    }
                });
            }
        });
    }

    private void handleRemove(ICommandSender sender, String[] args) {
        if (args.length < 2) {
            reply(sender, "§cUsage: /" + commandName + " remove <player|uuid>");
            return;
        }
        String input = args[1];
        UUID directUuid = UUIDUtils.tryFromString(input);
        final UUID tabUuid = directUuid != null ? null : PlayerUtils.getTrustedTabUuid(input);

        runAsync(() -> {
            UUID target = directUuid;
            if (target == null) {
                try {
                    target = store.findByName(input);
                } catch (IllegalArgumentException ambiguous) {
                    replyAsync(sender, "§c" + ambiguous.getMessage());
                    return;
                }
            }
            if (target == null) {
                target = tabUuid != null ? tabUuid : resolveFromMojang(input);
            }
            if (target == null) {
                replyAsync(sender, "§cCould not find player: " + input);
                return;
            }
            PlayerListEntry existing = store.get(target);
            boolean removed = store.remove(target);
            String displayName = existing == null ? input : existing.getName();
            replyAsync(
                sender,
                removed
                    ? "§aRemoved " + displayName + " from the " + store.getLabel() + "."
                    : "§c" + input + " is not on your " + store.getLabel() + "."
            );
        });
    }

    private UUID resolveFromMojang(String playerName) {
        if (mojangApi == null) {
            return null;
        }
        String uuidStr = mojangApi.fetchUUID(playerName);
        return uuidStr == null || uuidStr.isEmpty() || "ERROR".equals(uuidStr)
            ? null
            : UUIDUtils.tryFromString(uuidStr);
    }

    private void maybeAlsoBlockNickedPlayer(ICommandSender sender, String requestedName) {
        if (Mellow.nickUtils == null) {
            return;
        }
        String inGameName = null;
        for (String online : PlayerUtils.getOnlinePlayerNames()) {
            if (online.equalsIgnoreCase(requestedName)) {
                inGameName = online;
                break;
            }
        }
        if (inGameName == null || !Mellow.nickUtils.isNicked(inGameName)) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.thePlayer != null) {
            mc.thePlayer.sendChatMessage("/block add " + inGameName);
            reply(sender, "§7Also ran §f/block add " + inGameName + "§7 because they are nicked in your game.");
        }
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        if (args.length == 1) {
            return getListOfStringsMatchingLastWord(args, "add", "remove", "list", "import");
        }
        if (args.length == 2) {
            if ("list".equalsIgnoreCase(args[0])) {
                return getListOfStringsMatchingLastWord(args, PAGE_SUGGESTIONS);
            }
            if ("add".equalsIgnoreCase(args[0])) {
                return completeOnlinePlayers(args);
            }
            if ("remove".equalsIgnoreCase(args[0])) {
                Set<String> suggestions = new LinkedHashSet<>();
                for (PlayerListEntry entry : store.entries().values()) {
                    if (entry != null && entry.getName() != null && !entry.getName().trim().isEmpty()) {
                        suggestions.add(entry.getName());
                    }
                }
                suggestions.addAll(PlayerUtils.getOnlinePlayerNames());
                return suggestions.isEmpty() ? null : getListOfStringsMatchingLastWord(args, suggestions);
            }
        }
        return null;
    }
}
