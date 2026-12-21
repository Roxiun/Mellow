package com.roxiun.mellow.api.supplemental;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.net.LookupTracker;
import com.roxiun.mellow.net.MainThreadDispatcher;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.net.RateLimiter;
import com.roxiun.mellow.net.RequestCache;
import com.roxiun.mellow.util.ChatUtils;
import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/** Unified bounded-cache, rate-limited ping service supporting Aurora (Bordic) and Luna endpoints. */
public final class PingService {

    private static final String AURORA_PING_URL = "https://bordic.xyz/api/v2/resources/ping";
    private static final String LUNA_PING_URL = "https://lunaaaa.net/ping/";
    private static final long PING_TTL_MS = 300_000L;

    public enum Backend {
        AURORA("Aurora Ping API error"),
        LUNA("Luna Ping API error");

        private final String errorPrefix;

        Backend(String errorPrefix) {
            this.errorPrefix = errorPrefix;
        }
    }

    private final Backend backend;
    private final MellowHttp http;
    private final RateLimiter rateLimiter;
    private final LookupTracker<String> requests = new LookupTracker<>();
    private final RequestCache<String, Integer> pingCache = new RequestCache<>(
        1024,
        PING_TTL_MS,
        30_000L,
        value -> value != null && value >= 0
    );
    private final AtomicBoolean errorShownThisSession = new AtomicBoolean(false);

    public static PingService aurora() {
        return new PingService(Backend.AURORA, MellowHttp.shared());
    }

    public static PingService luna() {
        return new PingService(Backend.LUNA, MellowHttp.shared());
    }

    PingService(Backend backend, MellowHttp http) {
        this.backend = backend;
        this.http = http == null ? MellowHttp.shared() : http;
        this.rateLimiter = RateLimiter.cooldownOnly(30_000L, 300_000L, true, null);
    }

    public int getCachedPing(String key) {
        Integer ping = pingCache.getIfFresh(key);
        return ping == null ? -1 : ping;
    }

    public void storeInCache(String key, int ping) {
        if (key != null && !key.isEmpty()) {
            pingCache.put(key, ping);
        }
    }

    public synchronized void clearPlayer(String key) {
        if (key == null || key.isEmpty()) {
            return;
        }
        requests.remove(key);
        pingCache.remove(key);
    }

    public synchronized void clearCache() {
        requests.clear();
        pingCache.clear();
        errorShownThisSession.set(false);
    }

    public void fetchAsync(String key, String apiKey) {
        if (key == null || key.isEmpty()) {
            return;
        }
        if (backend == Backend.LUNA && (apiKey == null || apiKey.trim().isEmpty())) {
            return;
        }
        if (rateLimiter.isCoolingDown()) {
            return;
        }
        LookupTracker.Attempt attempt = requests.begin(key);
        if (attempt == null) {
            return;
        }
        AsyncExecutor.getInstance().supplementalIo(() -> {
            try {
                int ping = fetchPingBlocking(key, apiKey);
                synchronized (PingService.this) {
                    if (requests.isCurrent(key, attempt)) {
                        if (ping >= 0) {
                            pingCache.put(key, ping);
                        }
                        requests.finish(key, attempt, ping >= 0);
                    }
                }
            } catch (Exception e) {
                showErrorOnce(e);
                requests.finish(key, attempt, false);
            }
        });
    }

    public int fetchPingBlocking(String uuid, String apiKey) throws IOException {
        if (backend == Backend.LUNA && (apiKey == null || apiKey.trim().isEmpty())) {
            return -1;
        }
        if (!rateLimiter.tryAcquire()) {
            throw new IOException("Rate limited");
        }
        String url = backend == Backend.AURORA
            ? AURORA_PING_URL + "?uuid=" + MellowHttp.urlEncode(uuid)
            : LUNA_PING_URL + MellowHttp.urlEncode(uuid) + "?key=LunaAPI-" + MellowHttp.urlEncode(apiKey.trim());
        MellowHttp.HttpResponse response = http.get(url);
        rateLimiter.recordResponse(response.statusCode(), response.retryAfter());
        return backend == Backend.AURORA ? parseAurora(response) : parseLuna(response);
    }

    private static int parseAurora(MellowHttp.HttpResponse response) throws IOException {
        if (!response.isSuccessful()) {
            throw new IOException("HTTP " + response.statusCode());
        }
        if (response.body().isEmpty()) {
            return -1;
        }
        JsonObject json = MellowHttp.parseJsonObject(response.body());
        if (!json.has("success") || !json.get("success").getAsBoolean()) {
            throw new IOException("success=false from Aurora Ping API");
        }
        if (!json.has("data") || !json.get("data").isJsonArray()) {
            return -1;
        }
        JsonArray data = json.getAsJsonArray("data");
        for (JsonElement element : data) {
            if (element.isJsonObject()) {
                JsonObject entry = element.getAsJsonObject();
                if (entry.has("avg") && !entry.get("avg").isJsonNull()) {
                    return entry.get("avg").getAsInt();
                }
            }
        }
        return -1;
    }

    private static int parseLuna(MellowHttp.HttpResponse response) throws IOException {
        JsonObject json = null;
        if (!response.body().isEmpty()) {
            try {
                json = MellowHttp.parseJsonObject(response.body());
            } catch (RuntimeException ignored) {
            }
        }
        if (json != null && json.has("error") && !json.get("error").isJsonNull()) {
            throw new IOException(json.get("error").getAsString());
        }
        if (!response.isSuccessful()) {
            throw new IOException("HTTP " + response.statusCode());
        }
        if (json != null && json.has("last_ping") && !json.get("last_ping").isJsonNull()) {
            return json.get("last_ping").getAsInt();
        }
        return -1;
    }

    private void showErrorOnce(Exception error) {
        if (!errorShownThisSession.compareAndSet(false, true)) {
            return;
        }
        String detail = error == null || error.getMessage() == null ? "unknown" : error.getMessage();
        MainThreadDispatcher.run(() ->
            ChatUtils.sendMessage("§c" + backend.errorPrefix + ": §6" + detail)
        );
    }
}
