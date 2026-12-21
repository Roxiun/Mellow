package com.roxiun.mellow.feature.profileviewer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.roxiun.mellow.api.hypixel.HypixelPlayerData;
import com.roxiun.mellow.api.hypixel.ProviderId;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.stats.JsonStats;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** Extracts BedWars and Hypixel profile metadata for Profile Viewer from provider JSON. */
public final class PvDataParser {

    private static final String[] SOCIAL_KEYS = {
        "TWITTER", "YOUTUBE", "DISCORD", "HYPIXEL", "INSTAGRAM", "TWITCH", "TIKTOK"
    };

    private PvDataParser() {}

    public static PvSourceData parse(String rawJson, ProviderId providerId) {
        if (rawJson == null || rawJson.trim().isEmpty()) {
            return PvSourceData.empty();
        }
        try {
            return parse(MellowHttp.parseJsonObject(rawJson), providerId);
        } catch (RuntimeException ignored) {
            return PvSourceData.empty();
        }
    }

    public static PvSourceData parse(JsonObject root, ProviderId providerId) {
        if (root == null) {
            return PvSourceData.empty();
        }
        try {
            JsonObject player = extractPlayer(root, providerId);
            if (player == null) {
                return PvSourceData.empty();
            }
            JsonObject stats = JsonStats.getObject(player, "stats");
            JsonObject bedwars = JsonStats.getObject(stats, "Bedwars");
            JsonObject achievements = JsonStats.getObject(player, "achievements");
            JsonObject giftingMeta = JsonStats.getObject(player, "giftingMeta");
            JsonObject socialLinks = JsonStats.getObject(JsonStats.getObject(player, "socialMedia"), "links");

            Map<String, Integer> bedwarsStats = new HashMap<>();
            if (bedwars != null) {
                for (Map.Entry<String, JsonElement> entry : bedwars.entrySet()) {
                    Integer value = tryInt(entry.getValue());
                    if (value != null) {
                        bedwarsStats.put(entry.getKey(), value);
                    }
                }
            }

            int bedwarsLevel = JsonStats.getInt(achievements, "bedwars_level", 0);
            int networkLevel = (int) Math.floor(networkLevelFromExp(JsonStats.getDouble(player, "networkExp", 0.0)));
            int karma = JsonStats.getInt(player, "karma", 0);
            int gifted = JsonStats.getInt(giftingMeta, "ranksGiven", 0);
            int achievementPoints = JsonStats.getInt(player, "achievementPoints", 0);
            int tokens = JsonStats.getInt(bedwars, "coins", JsonStats.getInt(player, "coins", 0));
            int bedwarsExperience = JsonStats.getInt(bedwars, "Experience", 0);
            JsonObject slumber = JsonStats.getObject(bedwars, "slumber");
            int slumberTickets = slumber != null && slumber.has("total_tickets_earned")
                ? JsonStats.getInt(slumber, "total_tickets_earned", 0)
                : JsonStats.getInt(bedwars, "slumber.total_tickets_earned", 0);

            Map<String, String> socials = new HashMap<>();
            if (socialLinks != null) {
                for (String key : SOCIAL_KEYS) {
                    String value = JsonStats.getString(socialLinks, key, "");
                    if (!value.isEmpty() && !"0".equals(value)) {
                        socials.put(key.toUpperCase(Locale.ROOT), value);
                    }
                }
            }

            return new PvSourceData(
                bedwarsStats,
                socials,
                bedwarsLevel,
                networkLevel,
                karma,
                gifted,
                achievementPoints,
                tokens,
                slumberTickets,
                bedwarsExperience
            );
        } catch (RuntimeException ignored) {
            return PvSourceData.empty();
        }
    }

    private static JsonObject extractPlayer(JsonObject root, ProviderId providerId) {
        if (providerId == ProviderId.NADESHIKO) {
            JsonObject nested = JsonStats.getObject(root, "player");
            return !nested.entrySet().isEmpty() ? nested : root;
        }
        if (root.has("success") && !JsonStats.getBoolean(root, "success", false)) {
            return null;
        }
        return HypixelPlayerData.extractPlayerObject(root, providerId);
    }

    private static Integer tryInt(JsonElement element) {
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return null;
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (primitive.isNumber()) {
            return primitive.getAsInt();
        }
        if (primitive.isString()) {
            String raw = primitive.getAsString();
            if (raw.isEmpty()) return null;
            char first = raw.charAt(0);
            if ((first < '0' || first > '9') && first != '-') return null;
            try {
                return (int) Double.parseDouble(raw);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static double networkLevelFromExp(double exp) {
        if (exp < 0.0) {
            return 1.0;
        }
        double growth = 2500.0;
        double base = 10000.0;
        double reversePrefix = -(base - 0.5 * growth) / growth;
        return Math.floor(1.0 + reversePrefix + Math.sqrt(reversePrefix * reversePrefix + (2.0 / growth) * exp));
    }
}
