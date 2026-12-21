package com.roxiun.mellow.api.mojang;

import com.google.gson.JsonObject;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.net.RateLimiter;
import com.roxiun.mellow.net.RequestCache;
import com.roxiun.mellow.stats.JsonStats;
import com.roxiun.mellow.util.UUIDUtils;
import java.io.IOException;
import java.util.Locale;
import java.util.UUID;

/** Resolves Minecraft usernames to compact UUIDs across prioritized identity providers. */
public class MojangApi {

    private static final long FAILURE_CACHE_TTL_MS = 30_000L;
    private static final String[] ENDPOINTS = {
        "https://mowojang.seraph.si/",
        "https://mowojang.matdoes.dev/",
        "https://api.minecraftservices.com/minecraft/profile/lookup/name/",
        "https://api.minetools.eu/uuid/"
    };
    private static final int AUTHORITATIVE_INDEX = 2; // api.minecraftservices.com

    private final MellowHttp http;
    private final RateLimiter[] limiters;
    private final RequestCache<String, String> uuidCache = new RequestCache<>(
        4096,
        RequestCache.NO_EXPIRY,
        FAILURE_CACHE_TTL_MS,
        value -> value != null && !"ERROR".equals(value)
    );

    public MojangApi() {
        this(MellowHttp.shared(), createDefaultPrimaryLimiter());
    }

    MojangApi(MellowHttp http, RateLimiter primaryLimiter) {
        this.http = http == null ? MellowHttp.shared() : http;
        this.limiters = new RateLimiter[] {
            primaryLimiter == null ? createDefaultPrimaryLimiter() : primaryLimiter,
            RateLimiter.cooldownOnly(30_000L, 300_000L, true, null),
            RateLimiter.cooldownOnly(30_000L, 300_000L, true, null),
            RateLimiter.cooldownOnly(30_000L, 300_000L, true, null)
        };
    }

    public static RateLimiter createDefaultPrimaryLimiter() {
        // Leaves headroom below Mowojang's 120 req/min limit.
        return RateLimiter.slidingWindow(100, 60_000L, 60_000L, 60_000L, 600_000L, null);
    }

    public String fetchUUID(String username) {
        String key = normalizeUsername(username);
        if (key.isEmpty()) {
            return "ERROR";
        }
        String trimmed = username.trim();
        return uuidCache.get(key, () -> fetchUuidUncached(trimmed));
    }

    private String fetchUuidUncached(String username) {
        String encoded = MellowHttp.urlEncode(username);
        for (int i = 0; i < ENDPOINTS.length; i++) {
            RateLimiter limiter = limiters[i];
            if (!limiter.tryAcquire()) {
                continue;
            }
            try {
                MellowHttp.HttpResponse response = http.get(ENDPOINTS[i] + encoded);
                limiter.recordResponse(response.statusCode(), response.retryAfter());
                if (response.statusCode() == 200) {
                    String uuid = extractUuid(response.body());
                    if (!uuid.isEmpty()) {
                        return uuid;
                    }
                } else if (i == AUTHORITATIVE_INDEX && response.statusCode() == 404) {
                    return "ERROR";
                }
            } catch (IOException ignored) {
            }
        }
        return "ERROR";
    }

    private static String extractUuid(String body) {
        if (body == null || body.trim().isEmpty()) {
            return "";
        }
        try {
            JsonObject json = MellowHttp.parseJsonObject(body);
            String raw = JsonStats.getString(json, "id", "");
            if (raw.isEmpty()) {
                raw = JsonStats.getString(json, "uuid", "");
            }
            UUID parsed = UUIDUtils.tryFromString(raw);
            return parsed == null ? "" : UUIDUtils.toCompact(parsed);
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    public void clearCache() {
        uuidCache.clear();
    }

    private static String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase(Locale.ROOT);
    }
}
