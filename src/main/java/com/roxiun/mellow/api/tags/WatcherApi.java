package com.roxiun.mellow.api.tags;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.net.RateLimiter;
import com.roxiun.mellow.util.ChatUtils;
import com.roxiun.mellow.util.FormattingUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/** Watcher's Cubelify API (individual lookups, rolling 60 req/min quota per key). */
public class WatcherApi extends TagProvider {

    private static final String ENDPOINT = "https://api.watchertag.com/api/v1/cubelify";
    private static final int MAX_KEYS = 8;

    private final Map<String, RateLimiter> keyLimiters = new LinkedHashMap<>(16, 0.75f, true);
    private final LongSupplier clock;

    public WatcherApi() {
        this(MellowHttp.shared(), System::currentTimeMillis);
    }

    WatcherApi(MellowHttp http, LongSupplier clock) {
        super("Watcher", http, clock);
        this.clock = clock == null ? System::currentTimeMillis : clock;
    }

    public List<PlayerTag> fetchTags(String uuid, String name, String key) throws IOException {
        String apiKey = normalizeApiKey(key);
        if (apiKey.isEmpty()) {
            throw new IOException("A Watcher API key is required.");
        }
        String id = UUIDUtils.normalizeIdentifier(uuid);
        boolean useUuid = !id.isEmpty() && !"error".equals(id);
        if (!useUuid) {
            id = UUIDUtils.normalizeIdentifier(name);
        }
        if (id.isEmpty()) {
            throw new IOException("A player UUID or username is required.");
        }
        // Watcher returns no tags for compact UUIDs; its lookup requires hyphens.
        final String wireId = useUuid ? UUIDUtils.toDashed(id) : id;
        final boolean queryByUuid = useUuid;
        final String cacheKey = id + "|" + apiKey;

        // Avoid polluting the negative cache with local quota/cooldown denials when not cached.
        ProviderResult<List<PlayerTag>> cached = cache.getIfFresh(cacheKey);
        if (cached != null) {
            if (!cached.isSuccess()) {
                throw new IOException(cached.getError());
            }
            return new ArrayList<>(cached.getValue());
        }
        RateLimiter limiter = limiterForKey(apiKey);
        if (limiter.isCoolingDown()) {
            throw new IOException("Watcher rate limit reached; try again shortly.");
        }

        return fetchCachedSingle(cacheKey, () -> {
            if (!limiter.tryAcquire()) {
                throw new IOException("Watcher rate limit reached; try again shortly.");
            }
            String url = ENDPOINT + "?key=" + MellowHttp.urlEncode(apiKey)
                + (queryByUuid ? "&uuid=" : "&ign=") + MellowHttp.urlEncode(wireId);
            String body;
            try {
                body = requestJson(url, null, null);
                limiter.recordSuccess();
            } catch (HttpFailure error) {
                limiter.recordResponse(error.getStatus(), error.getRetryAfter());
                throw error;
            }
            return parseCubelifyResponse(body);
        });
    }

    public Map<String, ProviderResult<List<PlayerTag>>> fetchPlayers(Set<String> uuids, String key) {
        String apiKey = normalizeApiKey(key);
        if (apiKey.isEmpty()) {
            return allFailed(uuids, "A Watcher API key is required.");
        }
        Map<String, ProviderResult<List<PlayerTag>>> results = new LinkedHashMap<>();
        for (String uuid : uuids) {
            String id = UUIDUtils.normalizeIdentifier(uuid);
            try {
                results.put(id, ProviderResult.success(fetchTags(id, null, apiKey)));
            } catch (IOException error) {
                results.put(id, ProviderResult.failure(error.getMessage()));
            }
        }
        return results;
    }

    private synchronized RateLimiter limiterForKey(String apiKey) {
        RateLimiter limiter = keyLimiters.get(apiKey);
        if (limiter == null) {
            limiter = RateLimiter.slidingWindow(60, 60_000L, 60_000L, 60_000L, 300_000L, clock);
            keyLimiters.put(apiKey, limiter);
            while (keyLimiters.size() > MAX_KEYS) {
                keyLimiters.remove(keyLimiters.keySet().iterator().next());
            }
        }
        return limiter;
    }

    static List<PlayerTag> parseCubelifyResponse(String body) throws IOException {
        try {
            JsonObject root = MellowHttp.parseJsonObject(body);
            if (root.has("error") && !root.get("error").isJsonNull()
                && !"false".equals(root.get("error").getAsString())) {
                throw new IOException("Watcher error");
            }
            if (!root.has("tags") || !root.get("tags").isJsonArray()) {
                throw new IOException("Invalid Watcher tag response.");
            }
            JsonArray array = root.getAsJsonArray("tags");
            List<PlayerTag> tags = new ArrayList<>(array.size());
            for (JsonElement element : array) {
                JsonObject obj = element.getAsJsonObject();
                String label = ChatUtils.sanitizeSingleLine(obj.get("text").getAsString());
                if (label.isEmpty()) {
                    throw new IOException("Empty Watcher tag");
                }
                String type = label.toLowerCase(Locale.ROOT);
                String icon = resolveIcon(type, label);
                String color = FormattingUtils.legacyColor(obj.get("color").getAsInt());
                String detail = obj.has("tooltip") && !obj.get("tooltip").isJsonNull()
                    ? ChatUtils.sanitizeSingleLine(obj.get("tooltip").getAsString())
                    : "";
                String text = FormattingUtils.formatTagLabel(label, color)
                    + (detail.isEmpty() ? "" : " §7(" + detail + ")");
                tags.add(new PlayerTag("Watcher", type, text, FormattingUtils.formatTagBadge(icon, color), true));
            }
            return tags;
        } catch (IOException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IOException("Invalid Watcher tag response.");
        }
    }

    private static String resolveIcon(String type, String label) {
        switch (type) {
            case "blatant":
            case "bc":
                return "BC";
            case "closet":
            case "cc":
                return "CC";
            case "boosting":
            case "booster":
                return "B";
            case "sniper":
                return "S";
            default:
                return label;
        }
    }
}
