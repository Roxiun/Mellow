package com.roxiun.mellow.api.supplemental;

import com.google.gson.Gson;
import com.google.gson.annotations.SerializedName;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.net.RateLimiter;
import com.roxiun.mellow.net.RequestCache;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/** Aurora/Bordic stat-lookup API used by number denicking. */
public class AuroraApi {

    private static final Logger LOGGER = LogManager.getLogger("Mellow");
    private static final String BASE_URL = "https://bordic.xyz/api/v2/resources/lookup/";
    private static final long SUCCESS_CACHE_TTL_MS = 60_000L;
    private static final long FAILURE_CACHE_TTL_MS = 15_000L;
    private static final Gson GSON = new Gson();

    private final MellowHttp http;
    private final RateLimiter rateLimiter;
    private final RequestCache<String, AuroraResponse> queryCache = new RequestCache<>(
        512,
        SUCCESS_CACHE_TTL_MS,
        FAILURE_CACHE_TTL_MS,
        value -> value != null
    );

    public AuroraApi() {
        this(MellowHttp.shared());
    }

    AuroraApi(MellowHttp http) {
        this.http = http == null ? MellowHttp.shared() : http;
        this.rateLimiter = RateLimiter.cooldownOnly(30_000L, 300_000L, true, null);
    }

    public AuroraResponse queryStats(
        String type,
        String value,
        int range,
        int max,
        String apiKey
    ) throws IOException {
        String key = safe(apiKey);
        if (key.isEmpty()) {
            return null;
        }
        String cacheKey = buildCacheKey(type, value, range, max, key);
        AuroraResponse cached = queryCache.get(cacheKey, () -> fetchUncached(type, value, range, max, key));
        return copyResponse(cached);
    }

    private AuroraResponse fetchUncached(
        String type,
        String value,
        int range,
        int max,
        String apiKey
    ) {
        if (!rateLimiter.tryAcquire()) {
            return null;
        }
        String url = BASE_URL
            + MellowHttp.urlEncode(safe(type))
            + "?key=" + MellowHttp.urlEncode(apiKey)
            + "&value=" + MellowHttp.urlEncode(safe(value))
            + "&range=" + range
            + "&max=" + max;
        try {
            MellowHttp.HttpResponse response = http.get(url);
            rateLimiter.recordResponse(response.statusCode(), response.retryAfter());
            if (!response.isSuccessful() || response.body().isEmpty()) {
                LOGGER.warn("Aurora lookup failed with HTTP {}", response.statusCode());
                return null;
            }
            return GSON.fromJson(response.body(), AuroraResponse.class);
        } catch (Exception e) {
            LOGGER.warn("Aurora lookup error: {}", e.getMessage());
            return null;
        }
    }

    public void clearCache() {
        queryCache.clear();
    }

    private static AuroraResponse copyResponse(AuroraResponse source) {
        if (source == null) {
            return null;
        }
        AuroraResponse copy = new AuroraResponse();
        copy.success = source.success;
        copy.data = source.data == null ? Collections.emptyList() : new ArrayList<>(source.data);
        return copy;
    }

    private static String buildCacheKey(String type, String value, int range, int max, String apiKey) {
        return safe(type).toLowerCase(Locale.ROOT)
            + "|" + safe(value).toLowerCase(Locale.ROOT)
            + "|" + range + "|" + max + "|" + apiKey;
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    public static class AuroraResponse {
        @SerializedName("success")
        public boolean success;

        @SerializedName("data")
        public List<PlayerMatch> data;
    }

    public static class PlayerMatch {
        @SerializedName("name")
        public String name;

        @SerializedName("distance")
        public int distance;
    }
}
