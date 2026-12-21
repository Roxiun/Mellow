package com.roxiun.mellow.commands;

import java.util.Collections;
import java.util.List;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.ChatComponentText;

public final class MellowCommand extends MellowCommandBase {

    private static final String[] HELP_LINES = {
        "§r§5§l ⋆˙⟡ mellow ✧˚ §r",
        "§r§d     by roxiun",
        "§r§7original made by§d melissalmao,§r§7 fontaine by§d xanning",
        "",
        "§r§dzifro §7for name & upgrades hud, §r§djqsie §7for original emerald counter, §r§dignmuffin §7for various major new features, §r§derror-PNF §7for profile viewer",
        "",
        "§r§7Settings: OneConfig menu. Help: /mellow or /st.",
        "",
        "§r§5/bw <username>:§d Check a player's Bedwars stats and blacklist tags from all enabled APIs and the local blacklist.§r",
        "§r§5/sw <username>:§d Manually check skywars stats of a player.§r",
        "§r§5/mellowstats <player> [game|auto] [mode]:§d Check any supported game's stats.§r",
        "§r§5/pv [username] (aliases: /profileviewer, /bedwarsprofileviewer, /bwprofileviewer):§d Open the profile viewer UI for a player (self by default).§r",
        "§r§5/blacklist <add | remove | list | import> (aliases: /bl, /mblacklist):§d Manage your local blacklist.§r",
        "§r§5/annoylist <add | remove | list | import> (alias: /annoy):§d Add/remove/sync a player to your local annoy list.§r",
        "§r§5/tagignore <add | remove | list | import> (alias: /tignore):§d Suppress Coral/Xadia/Watcher tag alert lines for selected players.§r",
        "§r§5/coral|/urchin|/murchin <username>:§d View a player's Coral tags.§r",
        "§r§5/xadia|/mxadia <username>:§d View a player's Xadia tags.§r",
        "§r§5/denick <finals | beds> <number> [<finals | beds> <number>]:§d Search by finals, beds, or both.§r",
        "§r§5/skindenick <username>:§d Manually denick a player based on their skin.§r",
        "§r§5/refresh:§d Re-fetch tab stats for all visible players in the current live match.§r",
        "§r§5/mstatus <username>:§d Show Hypixel online status, last login, and Luna lobby message data.§r",
        "§r§5/namehistory|/nameh|/names|/nh <username>:§d View merged name history from Ashcon, Laby.net, and NameMC.§r",
        "§r§5/winstreak <username>:§d Show visible BedWars winstreak first, then Aurora fallback if configured.§r",
        "§r§5/clearcache:§d Clear profile, tab, ping, and client caches if you're having issues.§r",
        "§r§5/mdebug <all|state|scoreboard|pregame> (alias: /mellowdebug; board = scoreboard):§d Debug Mod API and game-state detection.§r",
        "§r§5/mreplay (alias: /mellowreplay):§d Open the replay browser. Use list, open/info/delete <id|index>, or tp/spectate <player>.§r",
        "§r§5/who:§d Hypixel command (optional auto-send); tab stats now fetch dynamically in-game.§r",
        ""
    };

    @Override
    public String getCommandName() {
        return "mellow";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "/mellow";
    }

    @Override
    public List<String> getCommandAliases() {
        return Collections.singletonList("st");
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        for (String line : HELP_LINES) {
            sender.addChatMessage(new ChatComponentText(line));
        }
    }
}
