package com.roxiun.mellow.api.hypixel;

import com.roxiun.mellow.api.ProviderResult;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public interface StatsProvider {

    ProviderId getProviderId();

    default String getDisplayName() {
        return getProviderId().getDisplayName();
    }

    default boolean requiresApiKey() {
        return false;
    }

    default boolean isConfigured() {
        return true;
    }

    ProviderResult<String> fetchPlayerDataResult(String uuid);

    default boolean supportsBatch() {
        return false;
    }

    default Map<String, ProviderResult<String>> fetchBatch(Set<String> uuids) {
        Map<String, ProviderResult<String>> results = new LinkedHashMap<>();
        for (String uuid : uuids) {
            results.put(uuid, fetchPlayerDataResult(uuid));
        }
        return results;
    }
}
