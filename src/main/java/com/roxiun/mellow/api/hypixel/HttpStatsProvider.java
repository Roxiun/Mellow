package com.roxiun.mellow.api.hypixel;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.util.UUIDUtils;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Unified HTTP stats provider backing Hypixel Public, Abyss, Bordic, Bedlify, and Nadeshiko. */
public final class HttpStatsProvider implements StatsProvider {

    public static final String HYPIXEL_ENDPOINT = "https://api.hypixel.net/v2/player?uuid=";
    public static final String ABYSS_ENDPOINT = "http://api.abyssoverlay.com/player?uuid=";
    public static final String BORDIC_ENDPOINT = "https://api.bordic.xyz/v3/cache/hypixel";
    public static final String BEDLIFY_ENDPOINT = "https://api.bedlify.xyz/v1/player/cache?uuid=";
    private static final String NADESHIKO_PREFIX = "https://nadeshiko.io/player/";
    private static final String NADESHIKO_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/91.0.4472.124 Safari/537.36";
    private static final Pattern NADESHIKO_DATA = Pattern.compile(
        "playerData = JSON.parse\\(decodeURIComponent\\(\"(.*?)\"\\)\\)"
    );

    private final ProviderId id;
    private final String endpointPrefix;
    private final String endpointSuffix;
    private final String batchEndpoint;
    private final String userAgent;
    private final Supplier<String> apiKeySupplier;
    private final MellowHttp http;

    private HttpStatsProvider(
        ProviderId id,
        String endpointPrefix,
        String endpointSuffix,
        String batchEndpoint,
        String userAgent,
        Supplier<String> apiKeySupplier,
        MellowHttp http
    ) {
        this.id = id;
        this.endpointPrefix = endpointPrefix;
        this.endpointSuffix = endpointSuffix;
        this.batchEndpoint = batchEndpoint;
        this.userAgent = userAgent;
        this.apiKeySupplier = apiKeySupplier;
        this.http = http == null ? MellowHttp.shared() : http;
    }

    public static HttpStatsProvider hypixelPublic(MellowOneConfig config) {
        return hypixelPublic(config, MellowHttp.shared());
    }

    public static HttpStatsProvider hypixelPublic(MellowOneConfig config, MellowHttp http) {
        return new HttpStatsProvider(
            ProviderId.HYPIXEL_PUBLIC,
            HYPIXEL_ENDPOINT,
            "",
            null,
            null,
            () -> config == null || config.hypixelApiKey == null ? "" : config.hypixelApiKey.trim(),
            http
        );
    }

    public static HttpStatsProvider abyss() {
        return abyss(MellowHttp.shared());
    }

    public static HttpStatsProvider abyss(MellowHttp http) {
        return new HttpStatsProvider(ProviderId.ABYSS, ABYSS_ENDPOINT, "", null, "node-ao/2.0.3", null, http);
    }

    public static HttpStatsProvider bordic() {
        return bordic(MellowHttp.shared());
    }

    public static HttpStatsProvider bordic(MellowHttp http) {
        return new HttpStatsProvider(
            ProviderId.BORDIC,
            BORDIC_ENDPOINT + "?uuid=",
            "",
            BORDIC_ENDPOINT,
            null,
            null,
            http
        );
    }

    public static HttpStatsProvider bedlify() {
        return bedlify(MellowHttp.shared());
    }

    public static HttpStatsProvider bedlify(MellowHttp http) {
        return new HttpStatsProvider(ProviderId.BEDLIFY, BEDLIFY_ENDPOINT, "", null, null, null, http);
    }

    public static HttpStatsProvider nadeshiko() {
        return nadeshiko(MellowHttp.shared());
    }

    public static HttpStatsProvider nadeshiko(MellowHttp http) {
        return new HttpStatsProvider(
            ProviderId.NADESHIKO,
            NADESHIKO_PREFIX,
            "/network",
            null,
            NADESHIKO_UA,
            null,
            http
        );
    }

    @Override
    public ProviderId getProviderId() {
        return id;
    }

    @Override
    public boolean requiresApiKey() {
        return apiKeySupplier != null;
    }

    @Override
    public boolean isConfigured() {
        return apiKeySupplier == null || !apiKeySupplier.get().isEmpty();
    }

    @Override
    public boolean supportsBatch() {
        return batchEndpoint != null;
    }

    @Override
    public ProviderResult<String> fetchPlayerDataResult(String uuid) {
        if (!isConfigured()) {
            return ProviderResult.failure(FetchFailureReason.MISSING_API_KEY, "Missing API key");
        }
        String trimmedUuid = uuid == null ? "" : uuid.trim();
        if (trimmedUuid.isEmpty()) {
            return ProviderResult.failure(FetchFailureReason.UUID_UNAVAILABLE, "Missing UUID");
        }

        Map<String, String> headers = apiKeySupplier == null
            ? Collections.emptyMap()
            : Collections.singletonMap("API-Key", apiKeySupplier.get());
        String url = endpointPrefix + MellowHttp.urlEncode(trimmedUuid) + endpointSuffix;
        String ua = userAgent != null ? userAgent : MellowHttp.defaultUserAgent();

        ProviderResult<String> result = executeGet(url, ua, headers);
        if (id != ProviderId.NADESHIKO || !result.isSuccess()) {
            return result;
        }
        return extractNadeshikoPayload(result.getValue());
    }

    @Override
    public Map<String, ProviderResult<String>> fetchBatch(Set<String> uuids) {
        if (batchEndpoint == null) {
            return StatsProvider.super.fetchBatch(uuids);
        }
        Map<String, ProviderResult<String>> results = new LinkedHashMap<>();
        if (uuids == null || uuids.isEmpty()) {
            return results;
        }

        JsonArray ids = new JsonArray();
        for (String uuid : uuids) {
            ids.add(new JsonPrimitive(uuid));
        }
        JsonObject body = new JsonObject();
        body.add("uuids", ids);

        String ua = userAgent != null ? userAgent : MellowHttp.defaultUserAgent();
        try {
            MellowHttp.HttpResponse response = http.postJson(
                batchEndpoint,
                ua,
                Collections.emptyMap(),
                body.toString(),
                true
            );
            if (!response.isSuccessful()) {
                ProviderResult<String> failure = failureForStatus(response);
                for (String uuid : uuids) {
                    results.put(uuid, failure);
                }
                return results;
            }
            JsonObject parsed = MellowHttp.parseJsonObject(response.body());
            Map<String, JsonElement> normalizedEntries = new LinkedHashMap<>();
            for (Map.Entry<String, JsonElement> entry : parsed.entrySet()) {
                normalizedEntries.put(UUIDUtils.normalizeIdentifier(entry.getKey()), entry.getValue());
            }
            for (String uuid : uuids) {
                JsonElement entry = normalizedEntries.get(UUIDUtils.normalizeIdentifier(uuid));
                results.put(
                    uuid,
                    entry != null && !entry.isJsonNull()
                        ? ProviderResult.success(entry.toString())
                        : ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "No cached player data")
                );
            }
        } catch (SocketTimeoutException e) {
            fillBatchFailure(results, uuids, FetchFailureReason.NETWORK_ERROR, "timeout");
        } catch (IOException e) {
            fillBatchFailure(results, uuids, FetchFailureReason.NETWORK_ERROR, e.getMessage());
        } catch (RuntimeException e) {
            fillBatchFailure(results, uuids, FetchFailureReason.PARSE_ERROR, e.getMessage());
        }
        return results;
    }

    private ProviderResult<String> executeGet(String url, String ua, Map<String, String> headers) {
        try {
            MellowHttp.HttpResponse response = http.get(url, ua, headers, true);
            if (!response.isSuccessful()) {
                return failureForStatus(response);
            }
            return ProviderResult.success(response.body());
        } catch (SocketTimeoutException e) {
            return ProviderResult.failure(FetchFailureReason.NETWORK_ERROR, "timeout");
        } catch (IOException e) {
            return ProviderResult.failure(FetchFailureReason.NETWORK_ERROR, e.getMessage());
        } catch (Exception e) {
            return ProviderResult.failure(FetchFailureReason.UNKNOWN, e.getMessage());
        }
    }

    private static ProviderResult<String> failureForStatus(MellowHttp.HttpResponse response) {
        if (response.statusCode() == 429) {
            return ProviderResult.failure(
                FetchFailureReason.RATE_LIMITED,
                "HTTP 429",
                response.retryAfter()
            );
        }
        return ProviderResult.failure(FetchFailureReason.PROVIDER_ERROR, "HTTP " + response.statusCode());
    }

    private static void fillBatchFailure(
        Map<String, ProviderResult<String>> results,
        Set<String> uuids,
        FetchFailureReason reason,
        String detail
    ) {
        ProviderResult<String> failure = ProviderResult.failure(reason, detail);
        for (String uuid : uuids) {
            results.put(uuid, failure);
        }
    }

    private static ProviderResult<String> extractNadeshikoPayload(String html) {
        Matcher match = NADESHIKO_DATA.matcher(html);
        if (!match.find()) {
            return ProviderResult.failure(FetchFailureReason.PARSE_ERROR, "Missing Nadeshiko player data");
        }
        try {
            return ProviderResult.success(URLDecoder.decode(match.group(1), StandardCharsets.UTF_8.name()));
        } catch (Exception error) {
            return ProviderResult.failure(FetchFailureReason.PARSE_ERROR, error.getMessage());
        }
    }
}
