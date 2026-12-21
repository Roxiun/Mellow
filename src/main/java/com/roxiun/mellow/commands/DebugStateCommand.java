package com.roxiun.mellow.commands;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.gamestate.GameSnapshot;
import com.roxiun.mellow.gamestate.HypixelFeatures;
import com.roxiun.mellow.gamestate.PartyState;
import com.roxiun.mellow.util.ChatUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.BlockPos;

public final class DebugStateCommand extends MellowCommandBase {

    @Override
    public String getCommandName() {
        return "mdebug";
    }

    @Override
    public List<String> getCommandAliases() {
        return Collections.singletonList("mellowdebug");
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/mdebug <all|state|scoreboard|pregame>";
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        String sub = args.length == 0 ? "all" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "all":
                sendState(sender);
                sendScoreboard(sender);
                sendPregame(sender);
                break;
            case "state":
                sendState(sender);
                break;
            case "scoreboard":
            case "board":
                sendScoreboard(sender);
                break;
            case "pregame":
                sendPregame(sender);
                break;
            default:
                reply(sender, "§cUsage: /mdebug <all|state|scoreboard|pregame>");
                break;
        }
    }

    private void sendState(ICommandSender sender) {
        HypixelFeatures features = HypixelFeatures.getInstance();
        GameSnapshot snapshot = features.getGameSnapshot();
        PartyState party = features.getPartyState();
        long updatedAt = snapshot.getUpdatedAt();
        long ageMs = updatedAt <= 0 ? -1 : System.currentTimeMillis() - updatedAt;
        int partySize = party.getMembers() == null ? 0 : party.getMembers().size();
        UUID leader = party.getLeader();

        List<String> lines = new ArrayList<>();
        lines.add("§d§lMellow Debug §7(State)");
        lines.add("§7Hypixel detected: §f" + snapshot.isOnHypixel());
        lines.add("§7GameType: §f" + snapshot.getGameType());
        lines.add("§7Server: §f" + safe(snapshot.getServerName()));
        lines.add("§7Mode: §f" + safe(snapshot.getMode()));
        lines.add("§7Map: §f" + safe(snapshot.getMap()));
        lines.add("§7Lobby: §f" + snapshot.isLobby() + " §7| Pregame: §f" + snapshot.isPregame());
        lines.add("§7Phase: §f" + snapshot.getPhase());
        lines.add("§7Bedwars session: §f" + features.isInBedwarsSession()
            + " §7| Bedwars match: §f" + features.isInBedwarsMatch());
        lines.add("§7Session: §f" + snapshot.getSessionId() + " §7| State version: §f" + snapshot.getStateVersion());
        lines.add("§7Location update age: §f" + (ageMs < 0 ? "never" : (ageMs + "ms")));
        lines.add("§7Party inParty: §f" + party.isInParty() + " §7| members: §f" + partySize);
        lines.add("§7Party leader UUID: §f" + (leader == null ? "none" : leader));
        ChatUtils.sendMultilineCommandMessage(sender, lines);
    }

    private void sendScoreboard(ICommandSender sender) {
        GameSnapshot snapshot = HypixelFeatures.getInstance().getGameSnapshot();
        List<String> lines = snapshot.getScoreboardLines();
        String title = snapshot.getScoreboardTitle();

        List<String> out = new ArrayList<>();
        out.add("§d§lMellow Debug §7(Scoreboard)");
        out.add("§7Title: §f" + (title.isEmpty() ? "<empty>" : title));
        out.add("§7Lines: §f" + lines.size());
        if (lines.isEmpty()) {
            out.add("§7(no sidebar lines)");
        } else {
            int limit = Math.min(lines.size(), 15);
            for (int i = 0; i < limit; i++) {
                out.add("§8[" + i + "] §f" + lines.get(i));
            }
        }
        ChatUtils.sendMultilineCommandMessage(sender, out);
    }

    private void sendPregame(ICommandSender sender) {
        HypixelFeatures features = HypixelFeatures.getInstance();
        GameSnapshot snapshot = features.getGameSnapshot();
        List<String> playerLines = new ArrayList<>();
        for (String line : snapshot.getScoreboardLines()) {
            String normalized = ChatUtils.sanitizeSingleLine(line).toLowerCase(Locale.ROOT);
            if (normalized.startsWith("players:") || normalized.startsWith("players ") || normalized.equals("players")) {
                playerLines.add(line);
            }
        }

        List<String> out = new ArrayList<>();
        out.add("§d§lMellow Debug §7(Pregame)");
        out.add("§7Config pregameStats: §f" + (Mellow.config != null && Mellow.config.pregameStats));
        out.add("§7Hypixel detected: §f" + snapshot.isOnHypixel());
        out.add("§7isInPregameLobby(): §f" + features.isInPregameLobby());
        out.add("§7isInBedwarsSession(): §f" + features.isInBedwarsSession());
        out.add("§7Players: lines found: §f" + playerLines.size());
        out.add("§7Phase: §f" + snapshot.getPhase());
        if (playerLines.isEmpty()) {
            out.add("§cNo scoreboard line starts with 'Players'/'Players:'");
        } else {
            for (String line : playerLines) {
                out.add("§7Players line: §f" + line);
            }
        }
        ChatUtils.sendMultilineCommandMessage(sender, out);
    }

    private static String safe(String value) {
        return value == null || value.isEmpty() ? "<empty>" : value;
    }

    @Override
    public List<String> addTabCompletionOptions(ICommandSender sender, String[] args, BlockPos pos) {
        return args.length == 1
            ? getListOfStringsMatchingLastWord(args, "all", "state", "scoreboard", "pregame")
            : null;
    }
}
