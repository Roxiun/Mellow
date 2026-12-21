package com.roxiun.mellow.api.hypixel;

import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.net.RateLimiter;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.LongSupplier;

/** Uses Abyss first and falls back to Bordic while Abyss is rate-limited. */
public final class SmartKeylessProvider implements StatsProvider {

    private static final long DEFAULT_COOLDOWN_MS = 30_000L;
    private static final long MAX_COOLDOWN_MS = 300_000L;

    private final StatsProvider[] providers;
    private final Map<ProviderId, RateLimiter> limiters = new EnumMap<>(ProviderId.class);

    public SmartKeylessProvider(StatsProvider abyss, StatsProvider bordic) {
        this(System::currentTimeMillis, abyss, bordic);
    }

    SmartKeylessProvider(LongSupplier clock, StatsProvider abyss, StatsProvider bordic) {
        this.providers = new StatsProvider[] { abyss, bordic };
        for (StatsProvider provider : providers) {
            limiters.put(
                provider.getProviderId(),
                RateLimiter.cooldownOnly(DEFAULT_COOLDOWN_MS, MAX_COOLDOWN_MS, false, clock)
            );
        }
    }

    @Override
    public ProviderId getProviderId() {
        return ProviderId.SMART_KEYLESS;
    }

    @Override
    public ProviderResult<String> fetchPlayerDataResult(String uuid) {
        for (StatsProvider provider : providers) {
            RateLimiter limiter = limiters.get(provider.getProviderId());
            if (limiter.isCoolingDown()) {
                continue;
            }
            ProviderResult<String> result = provider.fetchPlayerDataResult(uuid);
            if (result.getFailureReason() != FetchFailureReason.RATE_LIMITED) {
                if (result.isSuccess()) {
                    limiter.recordSuccess();
                }
                return result;
            }
            limiter.recordRateLimit(result.getRetryAfter());
        }
        return ProviderResult.failure(
            FetchFailureReason.RATE_LIMITED,
            "All configured providers are rate limited"
        );
    }

    public void resetCooldowns() {
        for (RateLimiter limiter : limiters.values()) {
            limiter.reset();
        }
    }
}
