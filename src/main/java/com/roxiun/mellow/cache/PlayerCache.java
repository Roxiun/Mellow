package com.roxiun.mellow.cache;

import com.google.gson.JsonObject;
import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.api.hypixel.HypixelPlayerData;
import com.roxiun.mellow.api.hypixel.ProviderId;
import com.roxiun.mellow.api.hypixel.ProviderManager;
import com.roxiun.mellow.api.hypixel.StatsProvider;
import com.roxiun.mellow.api.mojang.MojangApi;
import com.roxiun.mellow.api.tags.CoralApi;
import com.roxiun.mellow.api.tags.PlayerTag;
import com.roxiun.mellow.api.tags.TagReport;
import com.roxiun.mellow.api.tags.WatcherApi;
import com.roxiun.mellow.api.tags.XadiaApi;
import com.roxiun.mellow.config.MellowOneConfig;
import com.roxiun.mellow.net.AsyncExecutor;
import com.roxiun.mellow.net.MainThreadDispatcher;
import com.roxiun.mellow.net.RateLimiter;
import com.roxiun.mellow.net.RequestCache;
import com.roxiun.mellow.stats.PlayerStatsService;
import com.roxiun.mellow.stats.StatScope;
import com.roxiun.mellow.stats.StatsSelection;
import com.roxiun.mellow.util.ChatUtils;
import com.roxiun.mellow.util.PlayerUtils;
import com.roxiun.mellow.util.UUIDUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

/**
 * Coordinates player identity resolution, bounded LRU stats caching, provider cooldowns,
 * and concurrent external tag fetching.
 */
public class PlayerCache {

    private static final long STATS_TTL_MS = 300_000L;
    private static final long STATS_FAILURE_TTL_MS = 5_000L;
    private static final int STATS_CACHE_CAPACITY = 512;

    private final RequestCache<String, ProviderResult<JsonObject>> rawDataCache;
    private final Map<ProviderId, RateLimiter> providerLimiters = new EnumMap<>(ProviderId.class);
    private final MojangApi mojangApi;
    private final ProviderManager providerManager;
    private final CoralApi coralApi;
    private final XadiaApi xadiaApi;
    private final WatcherApi watcherApi;
    private final MellowOneConfig config;
    private final List<Runnable> extraCacheClearHooks = new ArrayList<>();
    private final AtomicBoolean hasWarnedMissingApiKey = new AtomicBoolean(false);

    public PlayerCache(
        MojangApi mojangApi,
        ProviderManager providerManager,
        CoralApi coralApi,
        XadiaApi xadiaApi,
        WatcherApi watcherApi,
        MellowOneConfig config
    ) {
        this(mojangApi, providerManager, coralApi, xadiaApi, watcherApi, config, System::currentTimeMillis);
    }

    PlayerCache(
        MojangApi mojangApi,
        ProviderManager providerManager,
        CoralApi coralApi,
        XadiaApi xadiaApi,
        WatcherApi watcherApi,
        MellowOneConfig config,
        LongSupplier clock
    ) {
        this.mojangApi = mojangApi;
        this.providerManager = providerManager;
        this.coralApi = coralApi;
        this.xadiaApi = xadiaApi;
        this.watcherApi = watcherApi;
        this.config = config;
        this.rawDataCache = new RequestCache<>(
            STATS_CACHE_CAPACITY,
            STATS_TTL_MS,
            STATS_FAILURE_TTL_MS,
            ProviderResult::isSuccess,
            clock
        );
        for (ProviderId id : ProviderId.values()) {
            providerLimiters.put(id, RateLimiter.cooldownOnly(30_000L, 300_000L, true, clock));
        }
    }

    public void addCacheClearHook(Runnable hook) {
        if (hook != null) {
            extraCacheClearHooks.add(hook);
        }
    }

    public PlayerProfile getProfile(String playerName) {
        ProfileFetchResult result = getProfileResult(playerName);
        if (!result.isSuccess() && result.getFailureReason() == FetchFailureReason.MISSING_API_KEY) {
            maybeWarnMissingApiKey(result.getProviderName());
        }
        return result.getProfile();
    }

    public ProfileFetchResult getIdentityResult(String name, boolean useTabUuid) {
        String uuid = resolveUuid(name, useTabUuid);
        if (uuid == null) {
            return ProfileFetchResult.failure(FetchFailureReason.UUID_UNAVAILABLE, "Could not resolve UUID", null);
        }
        return ProfileFetchResult.success(PlayerProfile.identity(uuid, name), null);
    }

    public ProfileFetchResult getProfileResult(String playerName) {
        return getScopedProfileResult(playerName, null, true, true);
    }

    public ProfileFetchResult getScopedProfileResult(
        String name,
        StatScope scope,
        boolean useTabUuid,
        boolean includeTags
    ) {
        return getSelectedProfileResult(name, StatsSelection.overall(scope), useTabUuid, includeTags);
    }

    public ProfileFetchResult getSelectedProfileResult(
        String name,
        StatsSelection selection,
        boolean useTabUuid,
        boolean includeTags
    ) {
        String uuid = resolveUuid(name, useTabUuid);
        if (uuid == null) {
            StatsProvider selected = getSelectedProvider();
            return ProfileFetchResult.failure(
                FetchFailureReason.UUID_UNAVAILABLE,
                "Could not resolve UUID",
                selected == null ? null : selected.getDisplayName()
            );
        }
        return getProfileForIdentity(name, uuid, includeTags, selection);
    }

    public ProfileFetchResult getProfileForIdentity(
        String name,
        String uuid,
        boolean includeTags,
        StatsSelection selection
    ) {
        StatsProvider provider = getSelectedProvider();
        if (provider == null) {
            return ProfileFetchResult.failure(FetchFailureReason.PROVIDER_ERROR, "No provider", null);
        }
        ProviderResult<JsonObject> raw = fetchRaw(provider, uuid);
        ProfileFetchResult result;
        if (raw.isSuccess()) {
            ProviderResult<PlayerProfile> parsed = PlayerStatsService.parse(
                uuid,
                name,
                raw.getValue(),
                provider.getProviderId(),
                selection
            );
            if (parsed.isSuccess()) {
                PlayerProfile profile = parsed.getValue();
                if (includeTags) {
                    profile = enrichProfileWithTags(profile);
                }
                result = ProfileFetchResult.success(profile, provider.getDisplayName());
            } else {
                result = toProfileFailure(parsed, provider.getDisplayName());
            }
        } else {
            result = toProfileFailure(raw, provider.getDisplayName());
        }
        if (!result.isSuccess() && result.getProfile() == null) {
            PlayerProfile identity = PlayerProfile.identity(uuid, name);
            if (includeTags) {
                identity = enrichProfileWithTags(identity);
            }
            return result.withProfile(identity);
        }
        return result;
    }

    /** Fetches enabled external tag providers concurrently so slow sources never block fast ones. */
    public PlayerProfile enrichProfileWithTags(PlayerProfile profile) {
        if (profile == null) {
            return null;
        }
        String uuid = profile.getUuid();
        if (uuid == null || uuid.trim().isEmpty() || "ERROR".equals(uuid)) {
            return profile;
        }

        boolean wantCoral = config != null && config.isCoralEnabled() && coralApi != null;
        boolean wantXadia = config != null && config.xadia && xadiaApi != null;
        boolean wantWatcher = config != null && config.watcher && watcherApi != null;
        if (!wantCoral && !wantXadia && !wantWatcher) {
            return profile;
        }

        int activeCount = (wantCoral ? 1 : 0) + (wantXadia ? 1 : 0) + (wantWatcher ? 1 : 0);
        if (activeCount == 1) {
            List<PlayerTag> tags = new ArrayList<>();
            Map<String, String> failures = new LinkedHashMap<>();
            if (wantCoral) {
                collectSingleTag("Coral", () -> coralApi.fetchTags(uuid, profile.getName(), config.getCoralApiKey()), tags, failures);
            } else if (wantXadia) {
                collectSingleTag("Xadia", () -> xadiaApi.fetchTags(uuid, profile.getName(), config.xadiaKey, config.xadiaVerifiedOnly), tags, failures);
            } else {
                collectSingleTag("Watcher", () -> watcherApi.fetchTags(uuid, profile.getName(), config.watcherKey), tags, failures);
            }
            return profile.withTags(new TagReport(tags, failures));
        }

        ExecutorService pool = AsyncExecutor.getInstance().supplementalPool();
        CompletableFuture<ProviderResult<List<PlayerTag>>> coralFuture = wantCoral
            ? CompletableFuture.supplyAsync(() -> callSingle(() -> coralApi.fetchTags(uuid, profile.getName(), config.getCoralApiKey())), pool)
            : null;
        CompletableFuture<ProviderResult<List<PlayerTag>>> xadiaFuture = wantXadia
            ? CompletableFuture.supplyAsync(() -> callSingle(() -> xadiaApi.fetchTags(uuid, profile.getName(), config.xadiaKey, config.xadiaVerifiedOnly)), pool)
            : null;
        CompletableFuture<ProviderResult<List<PlayerTag>>> watcherFuture = wantWatcher
            ? CompletableFuture.supplyAsync(() -> callSingle(() -> watcherApi.fetchTags(uuid, profile.getName(), config.watcherKey)), pool)
            : null;

        List<PlayerTag> tags = new ArrayList<>();
        Map<String, String> failures = new LinkedHashMap<>();
        mergeResult("Coral", coralFuture == null ? null : coralFuture.join(), tags, failures);
        mergeResult("Xadia", xadiaFuture == null ? null : xadiaFuture.join(), tags, failures);
        mergeResult("Watcher", watcherFuture == null ? null : watcherFuture.join(), tags, failures);
        return profile.withTags(new TagReport(tags, failures));
    }

    public void prefetchStats(Set<String> uuids) {
        StatsProvider provider = getSelectedProvider();
        if (provider == null || !provider.supportsBatch() || uuids == null || uuids.isEmpty()) {
            return;
        }
        List<String> ids = new ArrayList<>(uuids.size());
        for (String uuid : uuids) {
            ids.add(UUIDUtils.normalizeIdentifier(uuid));
        }
        for (int start = 0; start < ids.size(); start += 100) {
            Set<String> keys = new LinkedHashSet<>();
            for (String id : ids.subList(start, Math.min(start + 100, ids.size()))) {
                keys.add(buildRawDataCacheKey(provider, id));
            }
            rawDataCache.getAll(keys, missing -> {
                Set<String> players = new LinkedHashSet<>();
                for (String key : missing) {
                    players.add(key.substring(key.lastIndexOf(':') + 1));
                }
                Map<String, ProviderResult<String>> fetched = isCoolingDown(provider)
                    ? Collections.emptyMap()
                    : provider.fetchBatch(players);
                Map<String, ProviderResult<JsonObject>> result = new LinkedHashMap<>();
                for (String key : missing) {
                    String id = key.substring(key.lastIndexOf(':') + 1);
                    result.put(
                        key,
                        fetched.isEmpty()
                            ? ProviderResult.failure(FetchFailureReason.RATE_LIMITED, "Provider is cooling down")
                            : parseProviderResponse(provider, fetched.get(id))
                    );
                }
                return result;
            });
        }
    }

    /** Fetches roster tags across Coral, Xadia, and Watcher concurrently per 100-player batch. */
    public Map<String, TagReport> fetchTagReports(Set<String> uuids) {
        Map<String, TagReport> reports = new LinkedHashMap<>();
        if (uuids == null || uuids.isEmpty()) {
            return reports;
        }
        boolean wantCoral = config != null && config.isCoralEnabled() && coralApi != null;
        boolean wantXadia = config != null && config.xadia && xadiaApi != null;
        boolean wantWatcher = config != null && config.watcher && watcherApi != null;

        List<String> ids = new ArrayList<>(uuids.size());
        for (String uuid : uuids) {
            ids.add(UUIDUtils.normalizeIdentifier(uuid));
        }

        ExecutorService pool = AsyncExecutor.getInstance().supplementalPool();
        for (int start = 0; start < ids.size(); start += 100) {
            Set<String> batch = new LinkedHashSet<>(ids.subList(start, Math.min(ids.size(), start + 100)));
            CompletableFuture<Map<String, ProviderResult<List<PlayerTag>>>> coralFuture = wantCoral
                ? CompletableFuture.supplyAsync(() -> coralApi.fetchBatch(batch, config.getCoralApiKey()), pool)
                : CompletableFuture.completedFuture(Collections.emptyMap());
            CompletableFuture<Map<String, ProviderResult<List<PlayerTag>>>> xadiaFuture = wantXadia
                ? CompletableFuture.supplyAsync(() -> xadiaApi.fetchBatch(batch, config.xadiaKey, config.xadiaVerifiedOnly), pool)
                : CompletableFuture.completedFuture(Collections.emptyMap());
            CompletableFuture<Map<String, ProviderResult<List<PlayerTag>>>> watcherFuture = wantWatcher
                ? CompletableFuture.supplyAsync(() -> watcherApi.fetchPlayers(batch, config.watcherKey), pool)
                : CompletableFuture.completedFuture(Collections.emptyMap());

            Map<String, ProviderResult<List<PlayerTag>>> coral = coralFuture.join();
            Map<String, ProviderResult<List<PlayerTag>>> xadia = xadiaFuture.join();
            Map<String, ProviderResult<List<PlayerTag>>> watcher = watcherFuture.join();

            for (String id : batch) {
                List<PlayerTag> tags = new ArrayList<>();
                Map<String, String> errors = new LinkedHashMap<>();
                mergeResult("Coral", coral.get(id), tags, errors);
                mergeResult("Xadia", xadia.get(id), tags, errors);
                mergeResult("Watcher", watcher.get(id), tags, errors);
                reports.put(id, new TagReport(tags, errors));
            }
        }
        return reports;
    }

    public StatsProvider getSelectedProvider() {
        return providerManager == null ? null : providerManager.getSelectedProvider(config);
    }

    /** Returns the cached Hypixel JSON tree directly without stringify/re-parse overhead. */
    public JsonObject fetchRawJson(String playerName) {
        StatsProvider provider = getSelectedProvider();
        if (provider == null) {
            return null;
        }
        if (provider.requiresApiKey() && !provider.isConfigured()) {
            maybeWarnMissingApiKey(provider.getDisplayName());
            return null;
        }
        String uuid = resolveUuid(playerName, true);
        if (uuid == null) {
            return null;
        }
        ProviderResult<JsonObject> raw = fetchRaw(provider, uuid);
        return raw.isSuccess() ? raw.getValue() : null;
    }

    public void clearIdentityCache() {
        if (mojangApi != null) {
            mojangApi.clearCache();
        }
    }

    public void clearCache() {
        for (RateLimiter limiter : providerLimiters.values()) {
            limiter.reset();
        }
        if (providerManager != null) {
            providerManager.resetCooldowns();
        }
        clearIdentityCache();
        rawDataCache.clear();
        if (coralApi != null) {
            coralApi.clearCache();
        }
        if (xadiaApi != null) {
            xadiaApi.clearCache();
        }
        if (watcherApi != null) {
            watcherApi.clearCache();
        }
        for (Runnable hook : extraCacheClearHooks) {
            hook.run();
        }
    }

    /** Clears only tag-provider cache entries for one player. */
    public void clearPlayerTags(String uuid, String name) {
        if (coralApi != null) {
            coralApi.clearPlayer(uuid, name);
        }
        if (xadiaApi != null) {
            xadiaApi.clearPlayer(uuid, name);
        }
        if (watcherApi != null) {
            watcherApi.clearPlayer(uuid, name);
        }
    }

    /** Clears only stats-provider cache entries for one player. */
    public void clearPlayerStats(String playerName, String knownUuid) {
        String uuid = UUIDUtils.normalizeIdentifier(knownUuid);
        if (uuid.isEmpty() && playerName != null && !playerName.trim().isEmpty()) {
            UUID tabUuid = PlayerUtils.getTrustedTabUuid(playerName);
            if (tabUuid != null) {
                uuid = UUIDUtils.toCompact(tabUuid);
            }
        }
        if (!uuid.isEmpty()) {
            final String suffix = ":" + uuid;
            rawDataCache.removeMatching(key -> key.endsWith(suffix));
        }
    }

    public void clearPlayerStats(String playerName) {
        clearPlayerStats(playerName, null);
    }

    private String resolveUuid(String playerName, boolean useTabUuid) {
        if (playerName == null || playerName.trim().isEmpty()) {
            return null;
        }
        if (useTabUuid && PlayerUtils.hasTrustedTabUuid(playerName)) {
            String tabUuid = PlayerUtils.getUUIDFromPlayerName(playerName);
            if (tabUuid != null && !tabUuid.isEmpty()) {
                return tabUuid;
            }
        }
        if (mojangApi == null) {
            return null;
        }
        String uuid = mojangApi.fetchUUID(playerName);
        return uuid == null || uuid.isEmpty() || "ERROR".equals(uuid) ? null : uuid;
    }

    private String buildRawDataCacheKey(StatsProvider provider, String uuid) {
        String apiKeyPart = provider.requiresApiKey()
            ? (config == null || config.hypixelApiKey == null ? "" : config.hypixelApiKey.trim())
            : "";
        return provider.getProviderId().name() + ":" + apiKeyPart + ":" + UUIDUtils.normalizeIdentifier(uuid);
    }

    private boolean isCoolingDown(StatsProvider provider) {
        if (provider.getProviderId() == ProviderId.SMART_KEYLESS) {
            return false;
        }
        RateLimiter limiter = providerLimiters.get(provider.getProviderId());
        return limiter != null && limiter.isCoolingDown();
    }

    private ProviderResult<JsonObject> fetchRaw(StatsProvider provider, String uuid) {
        return rawDataCache.get(buildRawDataCacheKey(provider, uuid), () -> {
            if (isCoolingDown(provider)) {
                return ProviderResult.failure(FetchFailureReason.RATE_LIMITED, "Provider is cooling down");
            }
            return parseProviderResponse(provider, provider.fetchPlayerDataResult(uuid));
        });
    }

    private ProviderResult<JsonObject> parseProviderResponse(
        StatsProvider provider,
        ProviderResult<String> response
    ) {
        if (response == null) {
            return ProviderResult.failure(FetchFailureReason.NO_PLAYER_DATA, "Provider omitted player");
        }
        RateLimiter limiter = providerLimiters.get(provider.getProviderId());
        if (!response.isSuccess()) {
            if (response.getFailureReason() == FetchFailureReason.RATE_LIMITED
                && provider.getProviderId() != ProviderId.SMART_KEYLESS
                && limiter != null) {
                limiter.recordRateLimit(response.getRetryAfter());
            }
            return ProviderResult.failure(response.getFailureReason(), response.getError(), response.getRetryAfter());
        }
        if (limiter != null) {
            limiter.recordSuccess();
        }
        return HypixelPlayerData.parseResponse(response.getValue(), provider.getProviderId());
    }

    private static ProfileFetchResult toProfileFailure(ProviderResult<?> result, String providerName) {
        return ProfileFetchResult.failure(
            result == null ? FetchFailureReason.UNKNOWN : result.getFailureReason(),
            result == null ? "Unknown error" : result.getError(),
            providerName
        );
    }

    private void maybeWarnMissingApiKey(String providerName) {
        if (config == null || !config.showAutomaticStatsErrors) {
            return;
        }
        if (!hasWarnedMissingApiKey.compareAndSet(false, true)) {
            return;
        }
        MainThreadDispatcher.run(() ->
            ChatUtils.sendMessage(
                "§e" + providerName
                    + " is selected but no API key is configured. Add a key in §bAPI Keys > Hypixel§e"
                    + " or switch your Stats Provider to §bSmart Keyless§e."
            )
        );
    }

    @FunctionalInterface
    private interface TagCall {
        List<PlayerTag> call() throws IOException;
    }

    private static ProviderResult<List<PlayerTag>> callSingle(TagCall call) {
        try {
            return ProviderResult.success(call.call());
        } catch (IOException error) {
            return ProviderResult.failure(error.getMessage());
        }
    }

    private static void collectSingleTag(
        String source,
        TagCall call,
        List<PlayerTag> tags,
        Map<String, String> failures
    ) {
        try {
            tags.addAll(call.call());
        } catch (IOException error) {
            failures.put(source, error.getMessage());
        }
    }

    private static void mergeResult(
        String source,
        ProviderResult<List<PlayerTag>> result,
        List<PlayerTag> tags,
        Map<String, String> failures
    ) {
        if (result == null) {
            return;
        }
        if (result.isSuccess()) {
            if (result.getValue() != null) {
                tags.addAll(result.getValue());
            }
        } else {
            failures.put(source, result.getError());
        }
    }
}
