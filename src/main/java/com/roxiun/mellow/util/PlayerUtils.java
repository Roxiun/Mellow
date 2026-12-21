package com.roxiun.mellow.util;

import com.mojang.authlib.GameProfile;
import com.roxiun.mellow.api.mojang.MojangApi;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.scoreboard.ScorePlayerTeam;

public final class PlayerUtils {

    private PlayerUtils() {}

    public static String getUUIDFromPlayerName(String playerName) {
        UUID uuid = getTabUuid(playerName);
        return uuid == null ? null : UUIDUtils.toCompact(uuid);
    }

    public static UUID getTabUuid(String playerName) {
        if (playerName == null || playerName.isEmpty()) {
            return null;
        }
        Minecraft mc = Minecraft.getMinecraft();
        NetHandlerPlayClient netHandler = mc == null ? null : mc.getNetHandler();
        if (netHandler == null) {
            return null;
        }
        // O(1) exact-case fast path before falling back to case-insensitive scan.
        NetworkPlayerInfo exact = netHandler.getPlayerInfo(playerName);
        if (exact != null && exact.getGameProfile() != null) {
            return exact.getGameProfile().getId();
        }
        Collection<NetworkPlayerInfo> entries = netHandler.getPlayerInfoMap();
        if (entries == null) {
            return null;
        }
        for (NetworkPlayerInfo info : entries) {
            GameProfile profile = info == null ? null : info.getGameProfile();
            if (profile != null && playerName.equalsIgnoreCase(profile.getName())) {
                return profile.getId();
            }
        }
        return null;
    }

    public static UUID getTrustedTabUuid(String playerName) {
        UUID uuid = getTabUuid(playerName);
        return uuid != null && uuid.version() == 4 ? uuid : null;
    }

    public static UUID resolveLookupUuid(String playerName, MojangApi mojangApi) {
        if (playerName == null || playerName.trim().isEmpty()) {
            return null;
        }
        UUID trustedTabUuid = getTrustedTabUuid(playerName);
        if (trustedTabUuid != null) {
            return trustedTabUuid;
        }
        if (mojangApi == null) {
            return null;
        }
        String uuid = mojangApi.fetchUUID(playerName);
        if (uuid == null || uuid.isEmpty() || "ERROR".equals(uuid)) {
            return null;
        }
        return UUIDUtils.tryFromString(uuid);
    }

    public static boolean hasTrustedTabUuid(String playerName) {
        return getTrustedTabUuid(playerName) != null;
    }

    public static boolean isNickedOrNpc(String playerName) {
        UUID uuid = getTabUuid(playerName);
        if (uuid == null) {
            return false;
        }
        int version = uuid.version();
        return version == 1 || version == 3;
    }

    public static List<String> getOnlinePlayerNames() {
        Minecraft mc = Minecraft.getMinecraft();
        NetHandlerPlayClient netHandler = mc == null ? null : mc.getNetHandler();
        if (netHandler == null || netHandler.getPlayerInfoMap() == null) {
            return Collections.emptyList();
        }
        List<String> names = new ArrayList<>();
        for (NetworkPlayerInfo info : netHandler.getPlayerInfoMap()) {
            GameProfile profile = info == null ? null : info.getGameProfile();
            if (profile != null && profile.getName() != null && !profile.getName().isEmpty()) {
                names.add(profile.getName());
            }
        }
        return names;
    }

    public static String getRawTabListName(NetworkPlayerInfo info) {
        if (info == null || info.getGameProfile() == null) {
            return "";
        }
        if (info.getDisplayName() != null) {
            return info.getDisplayName().getFormattedText();
        }
        return ScorePlayerTeam.formatPlayerName(
            info.getPlayerTeam(),
            info.getGameProfile().getName()
        );
    }

    public static boolean hasObfuscatedFormatting(String value) {
        if (value == null || value.isEmpty()) {
            return false;
        }
        for (int i = 0; i < value.length() - 1; i++) {
            if (value.charAt(i) == '§') {
                char code = value.charAt(i + 1);
                if (code == 'k' || code == 'K') {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isObfuscatedTabEntry(NetworkPlayerInfo info) {
        return hasObfuscatedFormatting(getRawTabListName(info));
    }

    /** Extracts the active legacy color code (never bold/italic/etc.) from a leading team prefix. */
    public static String getTeamColor(String prefix) {
        String color = "§f";
        if (prefix == null) {
            return color;
        }
        for (int i = 0; i + 1 < prefix.length(); i += 2) {
            if (prefix.charAt(i) != '§') {
                break;
            }
            char code = Character.toLowerCase(prefix.charAt(i + 1));
            if (isColorHex(code)) {
                color = "§" + code;
            } else if (code == 'r') {
                color = "§f";
            }
        }
        return color;
    }

    /** Extracts the first Minecraft color code character ('0'-'9','a'-'f') anywhere in text, or '\0'. */
    public static char extractColorCode(String text) {
        if (text == null || text.isEmpty()) {
            return '\0';
        }
        for (int i = 0; i < text.length() - 1; i++) {
            if (text.charAt(i) == '§') {
                char code = Character.toLowerCase(text.charAt(i + 1));
                if (isColorHex(code)) {
                    return code;
                }
            }
        }
        return '\0';
    }

    public static boolean isColorHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f');
    }

    public static String[] getTabDisplayName2(String playerName) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null || mc.theWorld.getScoreboard() == null) {
            return new String[] { "", playerName, "" };
        }
        ScorePlayerTeam playerTeam = mc.theWorld.getScoreboard().getPlayersTeam(playerName);
        if (playerTeam == null) {
            return new String[] { "", playerName, "" };
        }
        String prefix = playerTeam.getColorPrefix();
        int length = prefix == null ? 0 : prefix.length();
        if (length == 10) {
            return new String[] { prefix, playerName, playerTeam.getColorSuffix() };
        }
        if (length == 8) {
            return new String[] { prefix, playerName, "" };
        }
        return new String[] { "", playerName, "" };
    }
}
