package com.roxiun.mellow.api.hypixel;

import com.roxiun.mellow.config.MellowOneConfig;
import java.util.EnumMap;
import java.util.Map;

public final class ProviderManager {

    private static final ProviderId[] FALLBACK_ORDER = {
        ProviderId.HYPIXEL_PUBLIC,
        ProviderId.NADESHIKO,
        ProviderId.ABYSS,
        ProviderId.BORDIC,
        ProviderId.BEDLIFY,
        ProviderId.SMART_KEYLESS
    };

    private final Map<ProviderId, StatsProvider> providers = new EnumMap<>(ProviderId.class);

    public void register(StatsProvider provider) {
        if (provider != null) {
            providers.put(provider.getProviderId(), provider);
        }
    }

    public StatsProvider getSelectedProvider(MellowOneConfig config) {
        ProviderId selected = config == null
            ? ProviderId.HYPIXEL_PUBLIC
            : ProviderId.fromConfigIndex(config.statsProvider);
        StatsProvider provider = providers.get(selected);
        if (provider != null) {
            return provider;
        }
        for (ProviderId fallback : FALLBACK_ORDER) {
            StatsProvider candidate = providers.get(fallback);
            if (candidate != null) {
                return candidate;
            }
        }
        return null;
    }

    public void resetCooldowns() {
        StatsProvider smart = providers.get(ProviderId.SMART_KEYLESS);
        if (smart instanceof SmartKeylessProvider) {
            ((SmartKeylessProvider) smart).resetCooldowns();
        }
    }
}
