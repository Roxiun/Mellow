package com.roxiun.mellow.api.tags;

import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.net.RequestCache;
import com.roxiun.mellow.util.UUIDUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.LongSupplier;

/** Shared transport, identifier normalization, and request caching for external tag providers. */
public abstract class TagProvider {

    private static final long SUCCESS_TTL_MS = 300_000L;
    private static final long FAILURE_TTL_MS = 10_000L;
    private static final int CACHE_CAPACITY = 1024;

    protected final String providerName;
    protected final MellowHttp http;
    protected final RequestCache<String, ProviderResult<List<PlayerTag>>> cache;

    protected TagProvider(String providerName, MellowHttp http, LongSupplier clock) {
        this.providerName = providerName;
        this.http = http == null ? MellowHttp.shared() : http;
        this.cache = new RequestCache<>(
            CACHE_CAPACITY,
            SUCCESS_TTL_MS,
            FAILURE_TTL_MS,
            ProviderResult::isSuccess,
            clock
        );
    }

    public final String getProviderName() {
        return providerName;
    }

    public void clearCache() {
        cache.clear();
    }

    public void clearPlayer(String uuid, String playerName) {
        String normalizedUuid = UUIDUtils.normalizeIdentifier(uuid);
        String normalizedName = UUIDUtils.normalizeIdentifier(playerName);
        cache.removeMatching(key ->
            matchesPrefix(key, normalizedUuid) || matchesPrefix(key, normalizedName)
        );
    }

    protected final List<PlayerTag> fetchCachedSingle(String cacheKey, CheckedSupplier fetch) throws IOException {
        ProviderResult<List<PlayerTag>> result = cache.get(cacheKey, () -> {
            try {
                List<PlayerTag> tags = fetch.get();
                return ProviderResult.success(
                    tags == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(tags))
                );
            } catch (HttpFailure error) {
                FetchFailureReason reason = error.getStatus() == 429
                    ? FetchFailureReason.RATE_LIMITED
                    : FetchFailureReason.PROVIDER_ERROR;
                return ProviderResult.failure(reason, error.getMessage(), error.getRetryAfter());
            } catch (IOException error) {
                return ProviderResult.failure(FetchFailureReason.NETWORK_ERROR, error.getMessage());
            }
        });
        if (!result.isSuccess()) {
            throw new IOException(result.getError());
        }
        return new ArrayList<>(result.getValue());
    }

    protected final Map<String, ProviderResult<List<PlayerTag>>> fetchCachedBatch(
        Set<String> rawIds,
        String keySuffix,
        CheckedBatchFetch fetch
    ) {
        Set<String> cacheKeys = new LinkedHashSet<>();
        for (String id : rawIds) {
            cacheKeys.add(UUIDUtils.normalizeIdentifier(id) + "|" + keySuffix);
        }
        Map<String, ProviderResult<List<PlayerTag>>> fetched = cache.getAll(cacheKeys, missing -> {
            Set<String> missingIds = new LinkedHashSet<>();
            for (String key : missing) {
                missingIds.add(key.substring(0, key.indexOf('|')));
            }
            Map<String, ProviderResult<List<PlayerTag>>> outcomes = new LinkedHashMap<>();
            try {
                Map<String, List<PlayerTag>> byId = fetch.fetch(missingIds);
                for (String key : missing) {
                    String id = key.substring(0, key.indexOf('|'));
                    if (byId.containsKey(id)) {
                        List<PlayerTag> tags = byId.get(id);
                        outcomes.put(
                            key,
                            ProviderResult.success(
                                tags == null
                                    ? Collections.emptyList()
                                    : Collections.unmodifiableList(new ArrayList<>(tags))
                            )
                        );
                    } else {
                        outcomes.put(key, ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "Provider omitted player"));
                    }
                }
            } catch (HttpFailure error) {
                FetchFailureReason reason = error.getStatus() == 429
                    ? FetchFailureReason.RATE_LIMITED
                    : FetchFailureReason.PROVIDER_ERROR;
                ProviderResult<List<PlayerTag>> failure = ProviderResult.failure(
                    reason,
                    error.getMessage(),
                    error.getRetryAfter()
                );
                for (String key : missing) {
                    outcomes.put(key, failure);
                }
            } catch (IOException error) {
                ProviderResult<List<PlayerTag>> failure = ProviderResult.failure(
                    FetchFailureReason.NETWORK_ERROR,
                    error.getMessage()
                );
                for (String key : missing) {
                    outcomes.put(key, failure);
                }
            }
            return outcomes;
        });

        Map<String, ProviderResult<List<PlayerTag>>> byId = new LinkedHashMap<>();
        for (Map.Entry<String, ProviderResult<List<PlayerTag>>> entry : fetched.entrySet()) {
            String key = entry.getKey();
            byId.put(key.substring(0, key.indexOf('|')), entry.getValue());
        }
        return byId;
    }

    /** Executes an HTTP GET or POST JSON request with redirect protection and safe error redaction. */
    protected final String requestJson(String url, String headerApiKey, String jsonBody) throws IOException {
        Map<String, String> headers = headerApiKey == null
            ? Collections.emptyMap()
            : Collections.singletonMap("X-API-Key", headerApiKey);
        try {
            MellowHttp.HttpResponse response = jsonBody == null
                ? http.get(url, MellowHttp.defaultUserAgent(), headers, false)
                : http.postJson(url, MellowHttp.defaultUserAgent(), headers, jsonBody, false);
            if (response.statusCode() != 200) {
                String detail = MellowHttp.extractErrorDetail(response.body(), headerApiKey);
                throw new HttpFailure(providerName, response.statusCode(), detail, response.retryAfter());
            }
            return response.body();
        } catch (HttpFailure error) {
            throw error;
        } catch (IOException error) {
            // Query-auth URLs may contain API keys; never surface raw transport messages in chat.
            throw new IOException(providerName + " API connection failed.");
        }
    }

    protected static String normalizeApiKey(String apiKey) {
        return apiKey == null ? "" : apiKey.trim();
    }

    protected static String selectIdentifier(String uuid, String playerName) {
        String id = UUIDUtils.normalizeIdentifier(uuid);
        if (id.isEmpty() || "error".equals(id)) {
            id = UUIDUtils.normalizeIdentifier(playerName);
        }
        return id;
    }

    protected static Map<String, ProviderResult<List<PlayerTag>>> allFailed(Set<String> uuids, String message) {
        Map<String, ProviderResult<List<PlayerTag>>> results = new LinkedHashMap<>();
        ProviderResult<List<PlayerTag>> failure = ProviderResult.failure(FetchFailureReason.MISSING_API_KEY, message);
        for (String uuid : uuids) {
            results.put(UUIDUtils.normalizeIdentifier(uuid), failure);
        }
        return results;
    }

    private static boolean matchesPrefix(String key, String prefix) {
        return key != null && prefix != null && !prefix.isEmpty() && key.startsWith(prefix + "|");
    }

    @FunctionalInterface
    protected interface CheckedSupplier {
        List<PlayerTag> get() throws IOException;
    }

    @FunctionalInterface
    protected interface CheckedBatchFetch {
        Map<String, List<PlayerTag>> fetch(Set<String> missingIds) throws IOException;
    }

    public static final class HttpFailure extends IOException {
        private final int status;
        private final String retryAfter;

        public HttpFailure(String provider, int status, String detail, String retryAfter) {
            super(provider + " API request failed with response code " + status + detail);
            this.status = status;
            this.retryAfter = retryAfter;
        }

        public int getStatus() {
            return status;
        }

        public String getRetryAfter() {
            return retryAfter;
        }
    }
}
