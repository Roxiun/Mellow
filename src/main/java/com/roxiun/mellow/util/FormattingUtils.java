package com.roxiun.mellow.util;

import net.minecraft.client.Minecraft;
import net.minecraft.scoreboard.ScorePlayerTeam;

public final class FormattingUtils {

    private FormattingUtils() {}

    /** Shared source styling for manual headings and automatic alerts. */
    public static String formatTagSource(String source, boolean bold) {
        String color;
        if ("Coral".equals(source)) {
            color = "§5";
        } else if ("Xadia".equals(source)) {
            color = "§d";
        } else if ("Watcher".equals(source)) {
            color = "§b";
        } else if ("Local".equals(source)) {
            color = "§c";
        } else {
            color = "§7";
        }
        return color + (bold ? "§l" : "") + source + "§r" + color;
    }

    public static String formatBedwarsWinstreakWithColor(int winstreak) {
        if (winstreak < 5) return "§7" + winstreak;
        if (winstreak < 15) return "§e" + winstreak;
        if (winstreak < 25) return "§6" + winstreak;
        if (winstreak < 40) return "§c" + winstreak;
        if (winstreak < 50) return "§4" + winstreak;
        if (winstreak < 75) return "§a" + winstreak;
        if (winstreak < 100) return "§2" + winstreak;
        if (winstreak < 250) return "§b" + winstreak;
        if (winstreak < 500) return "§3" + winstreak;
        return "§d" + winstreak;
    }

    public static boolean isHiddenOrEmptyWinstreakDisplay(String value) {
        if (value == null || value.isEmpty()) {
            return true;
        }
        String plain = ChatUtils.stripFormatting(value).trim();
        return plain.isEmpty() || "0".equals(plain) || "?".equals(plain) || "-".equals(plain);
    }

    public static String formatWinstreak(String text) {
        String color = "§r";
        int winstreak = Integer.parseInt(text);
        if (winstreak >= 20) {
            color = "§4";
        } else if (winstreak >= 10) {
            color = "§6";
        } else if (winstreak >= 5) {
            color = "§b";
        }
        return color + text;
    }

    public static String formatTagLabel(String label, String color) {
        return color + "§l" + label + "§r";
    }

    public static String formatTagBadge(String icon, String color) {
        return "§8[" + color + icon + "§8]§r";
    }

    /** Maps an RGB badge colour to the closest Minecraft 1.8 legacy chat colour. */
    public static String legacyColor(int rgb) {
        return MinecraftColor.closestCode(rgb);
    }

    public static String formatStars(String text) {
        try {
            return BedwarsStarFormatter.format(Integer.parseInt(text));
        } catch (NumberFormatException e) {
            return "§7[0✫]";
        }
    }

    public static String formatNickedPlayerName(String playerName) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null || mc.theWorld.getScoreboard() == null) {
            return playerName;
        }
        ScorePlayerTeam playerTeam = mc.theWorld.getScoreboard().getPlayersTeam(playerName);
        String[] tabData = PlayerUtils.getTabDisplayName2(playerName);
        if (playerTeam != null && playerTeam.getColorPrefix().length() >= 2) {
            String teamName = playerTeam.getRegisteredName();
            String teamInitial = teamName.isEmpty() ? "" : teamName.substring(0, 1).toUpperCase();
            String teamColor = PlayerUtils.getTeamColor(playerTeam.getColorPrefix());
            return teamColor + "§l" + teamInitial + " §r" + teamColor + tabData[1] + tabData[2];
        }
        return tabData[0] + tabData[1] + tabData[2];
    }
}
