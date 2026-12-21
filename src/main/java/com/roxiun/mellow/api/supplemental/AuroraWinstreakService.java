package com.roxiun.mellow.api.supplemental;

import com.google.gson.JsonObject;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.net.RateLimiter;
import com.roxiun.mellow.net.RequestCache;
import com.roxiun.mellow.util.UUIDUtils;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/** Fetches, caches, and pins BedWars winstreaks from the Bordic/Aurora winstreak endpoint. */
public class AuroraWinstreakService {

    private static final long SUCCESS_TTL_MS = 120_000L;
    private static final long FAILURE_TTL_MS = 15_000L;
    private static final String WINSTREAK_URL = "https://bordic.xyz/api/v2/resources/winstreak";
    private static final String[] WINSTREAK_KEYS = { "winstreak", "current_winstreak", "ws", "win_streak" };

    private final MellowHttp http;
    private final RateLimiter rateLimiter;
    private final RequestCache<String, Integer> cache = new RequestCache<>(
        1024,
        SUCCESS_TTL_MS,
        FAILURE_TTL_MS,
        value -> value != null && value >= 0
    );
    private final Map<String, Integer> matchValues = new ConcurrentHashMap<>();
    private final AtomicBoolean errorShownThisSession = new AtomicBoolean(false);

    public AuroraWinstreakService() {
        this(MellowHttp.shared());
    }

    AuroraWinstreakService(MellowHttp http) {
        this.http = http == null ? MellowHttp.shared() : http;
        this.rateLimiter = RateLimiter.cooldownOnly(30_000L, 300_000L, true, null);
    }

    public int getCachedWinstreak(String compactUuid) {
        String key = UUIDUtils.normalizeIdentifier(compactUuid);
        Integer cached = cache.getIfFresh(key);
        return cached == null ? -1 : cached;
    }

    public boolean hasMatchWinstreak(String compactUuid) {
        return matchValues.containsKey(UUIDUtils.normalizeIdentifier(compactUuid));
    }

    public int getMatchWinstreak(String compactUuid) {
        String key = UUIDUtils.normalizeIdentifier(compactUuid);
        Integer pinned = matchValues.get(key);
        return pinned != null ? pinned : getCachedWinstreak(key);
    }

    public void pinForMatch(String compactUuid, int value) {
        String key = UUIDUtils.normalizeIdentifier(compactUuid);
        if (!key.isEmpty() && value >= 0) {
            matchValues.put(key, value);
        }
    }

    public void clearMatch() {
        matchValues.clear();
    }

    public void clearPlayer(String compactUuid) {
        String key = UUIDUtils.normalizeIdentifier(compactUuid);
        if (key.isEmpty()) {
            return;
        }
        cache.remove(key);
        matchValues.remove(key);
    }

    public void clearCache() {
        cache.clear();
        matchValues.clear();
        errorShownThisSession.set(false);
    }

    public boolean markErrorShownIfFirst() {
        return errorShownThisSession.compareAndSet(false, true);
    }

    /** Returns a fresh cached winstreak or fetches it (coalescing concurrent requests). */
    public int getOrFetch(String compactUuid) throws IOException {
        String key = UUIDUtils.normalizeIdentifier(compactUuid);
        if (key.isEmpty()) {
            return -1;
        }
        Integer fresh = cache.getIfFresh(key);
        if (fresh != null) {
            return fresh;
        }
        final IOException[] failure = new IOException[1];
        Integer resolved = cache.get(key, () -> {
            try {
                return fetchWinstreakBlocking(key);
            } catch (IOException e) {
                failure[0] = e;
                return -1;
            }
        });
        if (failure[0] != null) {
            throw failure[0];
        }
        return resolved == null ? -1 : resolved;
    }

    public int fetchWinstreakBlocking(String compactUuid) throws IOException {
        if (!rateLimiter.tryAcquire()) {
            throw new IOException("Rate limited");
        }
        String url = WINSTREAK_URL + "?uuid=" + MellowHttp.urlEncode(UUIDUtils.normalizeIdentifier(compactUuid));
        MellowHttp.HttpResponse response = http.get(url);
        rateLimiter.recordResponse(response.statusCode(), response.retryAfter());

        JsonObject json = tryParseObject(response.body());
        if (json != null) {
            if (json.has("message") && !json.get("message").isJsonNull()) {
                String message = json.get("message").getAsString();
                if (message.contains("Invalid") || message.contains("Unauthorized")) {
                    throw new IOException(message);
                }
            }
            int winstreak = extractWinstreak(json);
            if (winstreak >= 0) {
                return winstreak;
            }
        }
        if (!response.isSuccessful()) {
            throw new IOException("HTTP " + response.statusCode());
        }
        return -1;
    }

    private static JsonObject tryParseObject(String body) {
        if (body == null || body.isEmpty()) {
            return null;
        }
        try {
            return MellowHttp.parseJsonObject(body);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static int extractWinstreak(JsonObject json) {
        int direct = findIntKey(json);
        if (direct >= 0) {
            return direct;
        }
        if (json.has("data") && json.get("data").isJsonObject()) {
            return findIntKey(json.getAsJsonObject("data"));
        }
        return -1;
    }

    private static int findIntKey(JsonObject obj) {
        for (String key : WINSTREAK_KEYS) {
            if (obj.has(key) && !obj.get(key).isJsonNull()) {
                try {
                    return obj.get(key).getAsInt();
                } catch (RuntimeException ignored) {
                }
            }
        }
        return -1;
    }
}
