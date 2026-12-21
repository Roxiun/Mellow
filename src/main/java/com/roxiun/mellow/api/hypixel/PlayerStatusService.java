package com.roxiun.mellow.api.hypixel;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.net.RequestCache;
import com.roxiun.mellow.stats.JsonStats;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;

/** Fetches and formats Hypixel online status, last login, cache timestamps, and Luna lobby messages. */
public final class PlayerStatusService {

    private static final long STATUS_CACHE_TTL_MS = 30_000L;
    private static final String HYPIXEL_STATUS_ENDPOINT = "https://api.hypixel.net/v2/status?uuid=";
    private static final String LUNA_CHAT_ENDPOINT = "https://lunaaaa.net/chat/";

    private final MellowHttp http;
    private final RequestCache<String, JsonObject> responseCache = new RequestCache<>(
        256,
        STATUS_CACHE_TTL_MS,
        5_000L,
        value -> value != null
    );

    public PlayerStatusService() {
        this(MellowHttp.shared());
    }

    public PlayerStatusService(MellowHttp http) {
        this.http = http == null ? MellowHttp.shared() : http;
    }

    public void clearCache() {
        responseCache.clear();
    }

    public boolean canQuery(MellowOneConfig config) {
        if (config == null) {
            return false;
        }
        return !normalize(config.hypixelApiKey).isEmpty()
            || !normalize(config.lunaPingApiKey).isEmpty()
            || usesCacheProvider(config.statsProvider);
    }

    public List<String> fetchStatusLines(String username, UUID uuid, MellowOneConfig config) {
        String hypixelKey = config == null ? "" : normalize(config.hypixelApiKey);
        String lunaKey = config == null ? "" : normalize(config.lunaPingApiKey);
        int providerIndex = config == null ? 0 : config.statsProvider;
        return fetchStatusLines(
            username,
            uuid,
            hypixelKey,
            lunaKey,
            usesCacheProvider(providerIndex),
            providerIndex == ProviderId.BEDLIFY.ordinal()
        );
    }

    public List<String> fetchStatusLines(
        String username,
        UUID uuid,
        String hypixelApiKey,
        String lunaApiKey,
        boolean useCacheProvider,
        boolean useBedlify
    ) {
        String hypixelKey = normalize(hypixelApiKey);
        String lunaKey = normalize(lunaApiKey);
        boolean hasHypixelKey = !hypixelKey.isEmpty();
        boolean hasLunaKey = !lunaKey.isEmpty();

        List<String> lines = new ArrayList<>();
        lines.add("§f" + username);

        if (hasHypixelKey) {
            addHypixelStatus(lines, fetchHypixelStatus(uuid, hypixelKey));
        }

        JsonObject playerData = null;
        if (useCacheProvider) {
            playerData = fetchCachedPlayer(uuid, useBedlify);
        } else if (hasHypixelKey) {
            playerData = fetchHypixelPlayer(uuid, hypixelKey);
        }

        if (useCacheProvider) {
            addCachedStatus(lines, playerData, !hasHypixelKey, useBedlify ? "Bedlify" : "Bordic");
        }
        addLastLogin(lines, playerData);

        if (hasLunaKey) {
            addLunaLobbyMessage(lines, fetchLunaLobbyHistory(uuid, lunaKey));
        }

        if (lines.size() == 1) {
            lines.add("§7No data available.");
        }
        return lines;
    }

    private JsonObject fetchHypixelStatus(UUID uuid, String apiKey) {
        String id = uuid.toString();
        return fetchJson(
            "hypixel-status|" + id + "|" + apiKey.hashCode(),
            HYPIXEL_STATUS_ENDPOINT + MellowHttp.urlEncode(id),
            Collections.singletonMap("API-Key", apiKey)
        );
    }

    private JsonObject fetchHypixelPlayer(UUID uuid, String apiKey) {
        String id = uuid.toString();
        return fetchJson(
            "hypixel-player|" + id + "|" + apiKey.hashCode(),
            HttpStatsProvider.HYPIXEL_ENDPOINT + MellowHttp.urlEncode(id),
            Collections.singletonMap("API-Key", apiKey)
        );
    }

    private JsonObject fetchCachedPlayer(UUID uuid, boolean useBedlify) {
        String id = uuid.toString();
        String endpoint = useBedlify
            ? HttpStatsProvider.BEDLIFY_ENDPOINT + MellowHttp.urlEncode(id)
            : HttpStatsProvider.BORDIC_ENDPOINT + "?uuid=" + MellowHttp.urlEncode(id);
        return fetchJson((useBedlify ? "bedlify" : "bordic") + "|" + id, endpoint, Collections.emptyMap());
    }

    private JsonObject fetchLunaLobbyHistory(UUID uuid, String apiKey) {
        String id = uuid.toString();
        String authKey = "LunaAPI-" + apiKey;
        Map<String, String> headers = new HashMap<>();
        headers.put("Authorization", "Bearer " + authKey);
        return fetchJson(
            "luna-chat|" + id + "|" + apiKey.hashCode(),
            LUNA_CHAT_ENDPOINT + MellowHttp.urlEncode(id) + "?key=" + MellowHttp.urlEncode(authKey),
            headers
        );
    }

    private JsonObject fetchJson(String cacheKey, String url, Map<String, String> headers) {
        return responseCache.get(cacheKey, () -> {
            try {
                MellowHttp.HttpResponse response = http.get(url, MellowHttp.defaultUserAgent(), headers, true);
                if (!response.isSuccessful() || response.body().isEmpty()) {
                    return null;
                }
                return MellowHttp.parseJsonObject(response.body());
            } catch (IOException | RuntimeException ignored) {
                return null;
            }
        });
    }

    private static void addHypixelStatus(List<String> lines, JsonObject json) {
        if (json == null || !JsonStats.getBoolean(json, "success", false) || !JsonStats.hasObject(json, "session")) {
            return;
        }
        JsonObject session = json.getAsJsonObject("session");
        if (!JsonStats.getBoolean(session, "online", false)) {
            lines.add("§rStatus: §7Hidden / Offline");
            return;
        }
        StringBuilder status = new StringBuilder("§aOnline");
        String gameType = JsonStats.getString(session, "gameType", "");
        String mode = JsonStats.getString(session, "mode", "");
        if (!gameType.isEmpty()) {
            status.append(" §7- §f").append(formatGameType(gameType));
            if (!mode.isEmpty() && !"LOBBY".equalsIgnoreCase(mode)) {
                status.append(" §7(").append(mode).append("§7)");
            }
        }
        lines.add("§rStatus: " + status);
    }

    private static void addLastLogin(List<String> lines, JsonObject json) {
        if (json == null || !JsonStats.getBoolean(json, "success", false) || !JsonStats.hasObject(json, "player")) {
            return;
        }
        JsonObject player = json.getAsJsonObject("player");
        long lastLogin = getLong(player, "lastLogin");
        if (lastLogin > 0L) {
            lines.add("§7Last login: §f" + formatUtcDateTime(lastLogin));
        }
    }

    private static void addCachedStatus(
        List<String> lines,
        JsonObject json,
        boolean inferOnlineStatus,
        String providerName
    ) {
        if (json == null || !JsonStats.getBoolean(json, "success", false) || !JsonStats.hasObject(json, "player")) {
            return;
        }
        JsonObject player = json.getAsJsonObject("player");
        long lastLogin = getLong(player, "lastLogin");
        long lastLogout = getLong(player, "lastLogout");
        if (lastLogin <= 0L || lastLogout <= 0L) {
            long updated = getLong(json, "lastUpdated");
            if (updated > 0L) {
                lines.add("§7" + providerName + " cache updated: §f" + formatUtcDateTime(updated));
            }
            return;
        }
        if (inferOnlineStatus) {
            lines.add(lastLogin > lastLogout ? "§rStatus: §aOnline" : "§rStatus: §7Hidden / Offline");
        }
    }

    private static void addLunaLobbyMessage(List<String> lines, JsonObject json) {
        if (json == null || !json.has("history") || !json.get("history").isJsonArray()) {
            return;
        }
        JsonObject entry = firstHistoryEntry(json.getAsJsonArray("history"));
        if (entry == null) {
            return;
        }
        String message = firstNonEmpty(entry, "message", "content", "msg", "text");
        if (message == null) {
            return;
        }
        long timestamp = firstTimestampSeconds(entry, "timestamp", "time", "date", "sent_at", "created_at");
        String line = "§7Last lobby msg: §f\"" + message + "\"";
        if (timestamp > 0L) {
            line += " §7(" + formatRelativeTime(timestamp) + ")";
        }
        lines.add(line);
    }

    private static JsonObject firstHistoryEntry(JsonArray history) {
        for (JsonElement element : history) {
            if (element != null && element.isJsonObject()) {
                return element.getAsJsonObject();
            }
        }
        return null;
    }

    private static String firstNonEmpty(JsonObject obj, String... keys) {
        for (String key : keys) {
            String value = JsonStats.getString(obj, key, "");
            if (!value.isEmpty()) {
                return value;
            }
        }
        return null;
    }

    private static long firstTimestampSeconds(JsonObject obj, String... keys) {
        for (String key : keys) {
            if (!obj.has(key) || obj.get(key).isJsonNull()) {
                continue;
            }
            try {
                long ts = (long) obj.get(key).getAsDouble();
                if (ts > 1_000_000_000_000L) {
                    ts /= 1000L;
                }
                if (ts > 0L) {
                    return ts;
                }
            } catch (RuntimeException ignored) {
            }
            long parsed = parseIsoSeconds(JsonStats.getString(obj, key, ""));
            if (parsed > 0L) {
                return parsed;
            }
        }
        return -1L;
    }

    private static long parseIsoSeconds(String iso) {
        if (iso == null || iso.isEmpty()) {
            return -1L;
        }
        for (String pattern : new String[] { "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'" }) {
            try {
                return utcFormat(pattern).parse(iso).getTime() / 1000L;
            } catch (Exception ignored) {
            }
        }
        return -1L;
    }

    private static long getLong(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) {
            return -1L;
        }
        try {
            return obj.get(key).getAsLong();
        } catch (RuntimeException ignored) {
            return -1L;
        }
    }

    private static boolean usesCacheProvider(int statsProvider) {
        ProviderId id = ProviderId.fromConfigIndex(statsProvider);
        return id == ProviderId.BORDIC || id == ProviderId.BEDLIFY || id == ProviderId.SMART_KEYLESS;
    }

    private static String formatGameType(String gameType) {
        String[] parts = gameType.toLowerCase(Locale.ROOT).replace('_', ' ').split(" ");
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    private static String formatUtcDateTime(long epochMillis) {
        return utcFormat("yyyy-MM-dd HH:mm:ss 'UTC'").format(new Date(epochMillis));
    }

    private static String formatRelativeTime(long unixSeconds) {
        long diff = Math.max(0L, System.currentTimeMillis() / 1000L - unixSeconds);
        if (diff < 60L) return diff + "s ago";
        if (diff < 3600L) return (diff / 60L) + "m ago";
        if (diff < 86_400L) return (diff / 3600L) + "h ago";
        return (diff / 86_400L) + "d ago";
    }

    private static SimpleDateFormat utcFormat(String pattern) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }
}
