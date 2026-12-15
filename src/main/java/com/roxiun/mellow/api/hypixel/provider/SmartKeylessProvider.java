package com.roxiun.mellow.api.hypixel.provider;

import com.roxiun.mellow.api.hypixel.provider.model.ProviderId;
import com.roxiun.mellow.api.model.FetchFailureReason;
import com.roxiun.mellow.api.model.ProviderResult;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

public final class SmartKeylessProvider implements StatsProvider {
    private final StatsProvider[] providers;
    private final LongSupplier clock;
    private final Map<ProviderId, Long> retryAt = new ConcurrentHashMap<>();

    public SmartKeylessProvider(StatsProvider abyss, StatsProvider bordic) {
        this(System::currentTimeMillis, abyss, bordic);
    }

    SmartKeylessProvider(LongSupplier clock, StatsProvider abyss, StatsProvider bordic) {
        this.clock = clock;
        this.providers = new StatsProvider[] { abyss, bordic };
    }

    @Override public ProviderId getProviderId() { return ProviderId.SMART_KEYLESS; }
    @Override public String getDisplayName() { return "Smart Keyless"; }

    @Override
    public ProviderResult<String> fetchPlayerDataResult(String uuid) {
        for (StatsProvider provider : providers) {
            ProviderId id = provider.getProviderId();
            if (clock.getAsLong() < retryAt.getOrDefault(id, 0L)) continue;
            ProviderResult<String> result = provider.fetchPlayerDataResult(uuid);
            if (result.getFailureReason() != FetchFailureReason.RATE_LIMITED) return result;
            retryAt.put(id, clock.getAsLong() + 30_000L);
        }
        return ProviderResult.failure(FetchFailureReason.RATE_LIMITED, "All configured providers are rate limited");
    }
}
