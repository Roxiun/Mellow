package com.roxiun.mellow.cache;

import static com.roxiun.mellow.support.HttpResponses.*;
import static org.junit.Assert.*;

import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.api.hypixel.ProviderId;
import com.roxiun.mellow.api.hypixel.ProviderManager;
import com.roxiun.mellow.api.hypixel.StatsProvider;
import com.roxiun.mellow.api.tags.CoralApi;
import com.roxiun.mellow.api.tags.WatcherApi;
import com.roxiun.mellow.api.tags.XadiaApi;
import com.roxiun.mellow.stats.GameRegistry;
import com.roxiun.mellow.stats.StatScope;
import com.roxiun.mellow.stats.StatsSelection;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;

public class PlayerCacheTest {

    private static final String BEDWARS_JSON =
        "{\"success\":true,\"player\":{\"displayname\":\"Alex\",\"stats\":{\"Bedwars\":{\"wins_bedwars\":15}}}}";

    @Test
    public void prefetchPopulatesCacheForSubsequentIdentityLookupsAndRespectsCooldown() {
        AtomicLong now = new AtomicLong(1_000L);
        AtomicInteger singleCalls = new AtomicInteger();
        AtomicInteger batchCalls = new AtomicInteger();
        boolean[] rateLimited = { false };

        StatsProvider batchProvider = new StatsProvider() {
            @Override public ProviderId getProviderId() { return ProviderId.HYPIXEL_PUBLIC; }
            @Override public boolean supportsBatch() { return true; }
            @Override public ProviderResult<String> fetchPlayerDataResult(String uuid) {
                singleCalls.incrementAndGet();
                return rateLimited[0]
                    ? ProviderResult.failure(FetchFailureReason.RATE_LIMITED, "HTTP 429", "45")
                    : ProviderResult.success(BEDWARS_JSON);
            }
            @Override public Map<String, ProviderResult<String>> fetchBatch(Set<String> uuids) {
                batchCalls.incrementAndGet();
                Map<String, ProviderResult<String>> out = new LinkedHashMap<>();
                for (String id : uuids) {
                    out.put(id, ProviderResult.success(BEDWARS_JSON));
                }
                return out;
            }
        };

        ProviderManager manager = new ProviderManager();
        manager.register(batchProvider);
        PlayerCache cache = new PlayerCache(null, manager, new CoralApi(), new XadiaApi(), new WatcherApi(), null, now::get);

        String uuid = "00000000000000000000000000000001";
        cache.prefetchStats(new LinkedHashSet<>(Arrays.asList(uuid)));
        assertEquals(1, batchCalls.get());

        ProfileFetchResult hit = cache.getProfileForIdentity("Alex", uuid, false, StatsSelection.overall(StatScope.BEDWARS));
        assertTrue(hit.isSuccess());
        assertEquals(15, hit.getProfile().getStats(GameRegistry.BEDWARS).getWins());
        assertEquals(0, singleCalls.get());

        // Clearing player stats forces a fresh lookup; 429 with Retry-After cools down the provider.
        cache.clearPlayerStats("Alex", uuid);
        rateLimited[0] = true;
        ProfileFetchResult limited = cache.getProfileForIdentity("Alex", uuid, false, StatsSelection.overall(StatScope.BEDWARS));
        assertEquals(FetchFailureReason.RATE_LIMITED, limited.getFailureReason());
        assertEquals(1, singleCalls.get());

        // Another player during the 45s cooldown short-circuits without hitting the provider.
        ProfileFetchResult blocked = cache.getProfileForIdentity("Sam", "00000000000000000000000000000002", false, StatsSelection.overall(StatScope.BEDWARS));
        assertEquals(FetchFailureReason.RATE_LIMITED, blocked.getFailureReason());
        assertEquals(1, singleCalls.get());

        now.addAndGet(45_000L);
        rateLimited[0] = false;
        ProfileFetchResult recovered = cache.getProfileForIdentity("Sam", "00000000000000000000000000000002", false, StatsSelection.overall(StatScope.BEDWARS));
        assertTrue(recovered.isSuccess());
        assertEquals(2, singleCalls.get());
    }
}
