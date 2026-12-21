package com.roxiun.mellow.api.hypixel;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.util.MinecraftColor;
import java.util.Locale;

import static com.roxiun.mellow.stats.JsonStats.*;

/** A provider response decoded once; game parsers do not depend on provider identity. */
public final class HypixelPlayerData {

    private final JsonObject player;
    private final String name;
    private final String formattedName;

    private HypixelPlayerData(JsonObject player, String name, String formattedName) {
        this.player = player;
        this.name = name;
        this.formattedName = formattedName;
    }

    public JsonObject player() {
        return player;
    }

    public String name() {
        return name;
    }

    public String formattedName() {
        return formattedName;
    }

    public long firstLogin() {
        long direct = getLong(player, "firstLogin", getLong(player, "first_login", 0L));
        return direct != 0L ? direct : getLong(getObject(player, "profile"), "first_login", 0L);
    }

    /** Validate the transport envelope before placing a successful response in the shared cache. */
    public static ProviderResult<JsonObject> parseResponse(String json, ProviderId providerId) {
        try {
            JsonObject root = MellowHttp.parseJsonObject(json);
            if (providerId == ProviderId.NADESHIKO) {
                if (!root.has("profile") && !root.has("stats") && !root.has("name")) {
                    return ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "No player data");
                }
                return ProviderResult.success(root);
            }
            if (!getBoolean(root, "success", false)) {
                return ProviderResult.failure(
                    FetchFailureReason.PROVIDER_ERROR,
                    getString(root, "cause", "Provider returned success=false")
                );
            }
            if (!root.has("player") || root.get("player").isJsonNull()) {
                return ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "No player data");
            }
            return ProviderResult.success(root);
        } catch (RuntimeException error) {
            return ProviderResult.failure(FetchFailureReason.PARSE_ERROR, error.getMessage());
        }
    }

    public static ProviderResult<HypixelPlayerData> decode(String json, ProviderId providerId) {
        try {
            return decode(MellowHttp.parseJsonObject(json), providerId);
        } catch (Exception e) {
            return ProviderResult.failure(FetchFailureReason.PARSE_ERROR, e.getMessage());
        }
    }

    public static ProviderResult<HypixelPlayerData> decode(JsonObject rootObject, ProviderId providerId) {
        try {
            JsonObject playerObject = extractPlayerObject(rootObject, providerId);
            if (playerObject == null || playerObject.entrySet().isEmpty()) {
                return ProviderResult.failure(
                    FetchFailureReason.NO_PLAYER_DATA,
                    "Provider returned no player data"
                );
            }
            String name = getString(playerObject, "displayname", getString(rootObject, "name", "[]"));
            if (providerId == ProviderId.NADESHIKO) {
                JsonObject profile = getObject(rootObject, "profile");
                name = getString(profile, "hypixel_displayname", getString(rootObject, "name", name));
            }
            String formattedName = formatNameWithRank(rootObject, playerObject, providerId, name);
            return ProviderResult.success(new HypixelPlayerData(playerObject, name, formattedName));
        } catch (Exception e) {
            return ProviderResult.failure(FetchFailureReason.PARSE_ERROR, e.getMessage());
        }
    }

    public static JsonObject extractPlayerObject(JsonObject root, ProviderId providerId) {
        if (root == null) {
            return null;
        }
        if (providerId == ProviderId.NADESHIKO) {
            return root;
        }
        return getBoolean(root, "success", false) ? getObject(root, "player") : null;
    }

    private static String formatNameWithRank(
        JsonObject rootObject,
        JsonObject playerObject,
        ProviderId providerId,
        String plainName
    ) {
        if (plainName == null || plainName.isEmpty() || "[]".equals(plainName)) {
            plainName = getString(rootObject, "name", "Unknown");
        }
        if (providerId == ProviderId.NADESHIKO) {
            JsonObject profile = getObject(rootObject, "profile");
            String tagged = getString(profile, "tagged_name", "");
            if (!tagged.isEmpty()) {
                return tagged;
            }
            String tag = getString(profile, "tag", "");
            return tag.isEmpty() ? plainName : tag + " " + plainName;
        }

        String prefix = normalizeFormatting(getString(playerObject, "prefix", ""));
        if (!prefix.isEmpty()) {
            return prefix + " " + plainName;
        }

        String staffRank = getString(playerObject, "rank", "");
        if (!staffRank.isEmpty() && !"NONE".equalsIgnoreCase(staffRank) && !"NORMAL".equalsIgnoreCase(staffRank)) {
            return formatStaffRank(staffRank) + " " + plainName;
        }

        String newPackageRank = getString(playerObject, "newPackageRank", "");
        String packageRank = getString(playerObject, "packageRank", "");
        String monthlyRank = getString(playerObject, "monthlyPackageRank", "");

        String plusColor = MinecraftColor.codeByName(getString(playerObject, "rankPlusColor", "RED"), "§c");
        String monthlyColor = MinecraftColor.codeByName(getString(playerObject, "monthlyRankColor", "GOLD"), "§6");

        if ("SUPERSTAR".equalsIgnoreCase(monthlyRank)) {
            return monthlyColor + "[MVP" + plusColor + "++" + monthlyColor + "] " + plainName;
        }
        if (matchesRank(newPackageRank, packageRank, "MVP_PLUS")) {
            return "§b[MVP" + plusColor + "+§b] " + plainName;
        }
        if (matchesRank(newPackageRank, packageRank, "MVP")) {
            return "§b[MVP] " + plainName;
        }
        if (matchesRank(newPackageRank, packageRank, "VIP_PLUS")) {
            return "§a[VIP§6+§a] " + plainName;
        }
        if (matchesRank(newPackageRank, packageRank, "VIP")) {
            return "§a[VIP] " + plainName;
        }
        return plainName;
    }

    private static boolean matchesRank(String newRank, String legacyRank, String target) {
        return target.equalsIgnoreCase(newRank) || target.equalsIgnoreCase(legacyRank);
    }

    private static String formatStaffRank(String rank) {
        switch (rank.toUpperCase(Locale.ROOT)) {
            case "ADMIN": return "§c[ADMIN]";
            case "MODERATOR": return "§2[MOD]";
            case "HELPER": return "§9[HELPER]";
            case "YOUTUBER": return "§c[§fYOUTUBE§c]";
            case "GAME_MASTER": return "§2[GM]";
            case "OWNER": return "§c[OWNER]";
            default: return "§f[" + rank + "]";
        }
    }

    private static long getLong(JsonObject object, String key, long fallback) {
        if (object == null || key == null) {
            return fallback;
        }
        try {
            JsonElement value = object.get(key);
            return value == null || value.isJsonNull() ? fallback : value.getAsLong();
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }
}
