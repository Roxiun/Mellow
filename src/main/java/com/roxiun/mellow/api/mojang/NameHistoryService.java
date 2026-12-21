package com.roxiun.mellow.api.mojang;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.net.RequestCache;
import com.roxiun.mellow.stats.JsonStats;
import com.roxiun.mellow.util.UUIDUtils;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Aggregates Minecraft username history concurrently across Ashcon, Laby.net, and NameMC. */
public final class NameHistoryService {

    private static final long HISTORY_CACHE_TTL_MS = 1_800_000L;
    private static final long FAILURE_CACHE_TTL_MS = 15_000L;
    private static final String BROWSER_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36";
    private static final Pattern NAMEMC_NAME_PATTERN = Pattern.compile(
        "<a[^>]+href=[\"']/search\\?q=([^\"']+)[\"'][^>]*>([^<]+)</a>"
    );
    private static final Pattern NAMEMC_DATE_PATTERN = Pattern.compile(
        "<time[^>]+datetime=[\"']([^\"']+)[\"']"
    );
    private static final String[] DATE_PATTERNS = {
        "yyyy-MM-dd'T'HH:mm:ss.SSSX",
        "yyyy-MM-dd'T'HH:mm:ssX",
        "yyyy-MM-dd"
    };

    private final MellowHttp http;
    private final RequestCache<String, List<NameEntry>> historyCache = new RequestCache<>(
        512,
        HISTORY_CACHE_TTL_MS,
        FAILURE_CACHE_TTL_MS,
        entries -> entries != null && !entries.isEmpty()
    );

    public NameHistoryService() {
        this(MellowHttp.shared());
    }

    public NameHistoryService(MellowHttp http) {
        this.http = http == null ? MellowHttp.shared() : http;
    }

    public void clearCache() {
        historyCache.clear();
    }

    public List<NameEntry> getMergedHistory(UUID uuid) {
        if (uuid == null) {
            return Collections.emptyList();
        }
        String dashed = uuid.toString();
        String compact = UUIDUtils.toCompact(uuid);
        List<NameEntry> cached = historyCache.get(dashed, () -> fetchMergedUncached(dashed, compact));
        return cached == null ? new ArrayList<>() : new ArrayList<>(cached);
    }

    public static String formatDate(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        for (String pattern : DATE_PATTERNS) {
            try {
                Date parsed = utcFormat(pattern).parse(value);
                return utcFormat("yyyy-MM-dd").format(parsed);
            } catch (Exception ignored) {
            }
        }
        return value;
    }

    private List<NameEntry> fetchMergedUncached(String dashedUuid, String compactUuid) {
        ExecutorService pool = AsyncExecutor.getInstance().supplementalPool();
        CompletableFuture<List<NameEntry>> ashcon = CompletableFuture.supplyAsync(
            () -> fetchAshcon(dashedUuid), pool
        );
        CompletableFuture<List<NameEntry>> laby = CompletableFuture.supplyAsync(
            () -> fetchLaby(compactUuid), pool
        );
        CompletableFuture<List<NameEntry>> namemc = CompletableFuture.supplyAsync(
            () -> fetchNameMc(dashedUuid), pool
        );

        Map<String, NameEntry> merged = new LinkedHashMap<>();
        addEntries(merged, ashcon.join());
        addEntries(merged, laby.join());
        addEntries(merged, namemc.join());
        return Collections.unmodifiableList(new ArrayList<>(merged.values()));
    }

    private static void addEntries(Map<String, NameEntry> map, List<NameEntry> entries) {
        if (entries == null) {
            return;
        }
        for (NameEntry entry : entries) {
            if (entry == null || entry.name == null || entry.name.isEmpty()) {
                continue;
            }
            String key = entry.name.toLowerCase(Locale.ROOT);
            NameEntry existing = map.get(key);
            if (existing == null || (existing.date == null && entry.date != null)) {
                map.put(key, entry);
            }
        }
    }

    private List<NameEntry> fetchAshcon(String dashedUuid) {
        try {
            MellowHttp.HttpResponse response = http.get("https://api.ashcon.app/mojang/v2/user/" + dashedUuid);
            if (!response.isSuccessful() || response.body().isEmpty()) {
                return null;
            }
            JsonObject json = MellowHttp.parseJsonObject(response.body());
            if (!json.has("username_history") || !json.get("username_history").isJsonArray()) {
                return null;
            }
            JsonArray history = json.getAsJsonArray("username_history");
            List<NameEntry> entries = new ArrayList<>(history.size());
            for (int i = history.size() - 1; i >= 0; i--) {
                JsonObject obj = history.get(i).getAsJsonObject();
                String name = JsonStats.getString(obj, "username", "");
                String changedAt = JsonStats.getString(obj, "changed_at", "");
                if (!name.isEmpty()) {
                    entries.add(new NameEntry(name, changedAt.isEmpty() ? null : changedAt));
                }
            }
            return entries;
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<NameEntry> fetchLaby(String compactUuid) {
        try {
            MellowHttp.HttpResponse response = http.get("https://laby.net/api/v3/user/" + compactUuid + "/profile");
            if (!response.isSuccessful() || response.body().isEmpty()) {
                return null;
            }
            JsonObject json = MellowHttp.parseJsonObject(response.body());
            JsonArray history = json.has("name_history") && json.get("name_history").isJsonArray()
                ? json.getAsJsonArray("name_history")
                : (json.has("username_history") && json.get("username_history").isJsonArray()
                    ? json.getAsJsonArray("username_history") : null);
            if (history == null) {
                return null;
            }
            List<NameEntry> entries = new ArrayList<>(history.size());
            for (int i = history.size() - 1; i >= 0; i--) {
                JsonElement element = history.get(i);
                if (!element.isJsonObject()) {
                    continue;
                }
                JsonObject obj = element.getAsJsonObject();
                String name = JsonStats.getString(obj, "username", JsonStats.getString(obj, "name", ""));
                if (name.isEmpty()) {
                    continue;
                }
                String changedAt = null;
                if (obj.has("timestamp") && !obj.get("timestamp").isJsonNull()) {
                    long ts = obj.get("timestamp").getAsLong();
                    if (ts > 1_000_000_000_000L) {
                        ts /= 1000L;
                    }
                    changedAt = utcFormat("yyyy-MM-dd'T'HH:mm:ss'Z'").format(new Date(ts * 1000L));
                } else {
                    String raw = JsonStats.getString(obj, "changed_at", "");
                    if (!raw.isEmpty()) {
                        changedAt = raw;
                    }
                }
                entries.add(new NameEntry(name, changedAt));
            }
            return entries;
        } catch (Exception ignored) {
            return null;
        }
    }

    private List<NameEntry> fetchNameMc(String dashedUuid) {
        try {
            MellowHttp.HttpResponse response = http.get(
                "https://namemc.com/profile/" + dashedUuid,
                BROWSER_UA,
                Collections.singletonMap("Accept", "text/html,application/xhtml+xml"),
                true
            );
            if (!response.isSuccessful() || response.body().isEmpty()) {
                return null;
            }
            String html = response.body();
            int start = html.indexOf("id=\"minecraft-names\"");
            if (start < 0) start = html.indexOf("id=\"names\"");
            if (start < 0) start = html.indexOf("Name History");
            if (start < 0) {
                return null;
            }
            String section = html.substring(start, Math.min(start + 8000, html.length()));
            List<String> dates = new ArrayList<>();
            Matcher dateMatcher = NAMEMC_DATE_PATTERN.matcher(section);
            while (dateMatcher.find()) {
                dates.add(dateMatcher.group(1));
            }
            List<String> names = new ArrayList<>();
            Matcher nameMatcher = NAMEMC_NAME_PATTERN.matcher(section);
            while (nameMatcher.find()) {
                String rawName = nameMatcher.group(2).trim();
                if (!rawName.isEmpty()) {
                    names.add(URLDecoder.decode(rawName, StandardCharsets.UTF_8.name()));
                }
            }
            if (names.isEmpty()) {
                return null;
            }
            List<NameEntry> entries = new ArrayList<>(names.size());
            for (int i = 0; i < names.size(); i++) {
                entries.add(new NameEntry(names.get(i), i < dates.size() ? dates.get(i) : null));
            }
            return entries;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static SimpleDateFormat utcFormat(String pattern) {
        SimpleDateFormat format = new SimpleDateFormat(pattern, Locale.ROOT);
        format.setTimeZone(TimeZone.getTimeZone("UTC"));
        return format;
    }

    public static final class NameEntry {
        public final String name;
        public final String date;

        public NameEntry(String name, String date) {
            this.name = name;
            this.date = date;
        }
    }
}
