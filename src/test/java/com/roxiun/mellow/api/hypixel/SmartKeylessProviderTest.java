package com.roxiun.mellow.api.hypixel;

import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import org.junit.Test;
import static org.junit.Assert.*;

public class SmartKeylessProviderTest {

    private long now;
    private final Stub abyss = new Stub(ProviderId.ABYSS);
    private final Stub bordic = new Stub(ProviderId.BORDIC);
    private final SmartKeylessProvider smart = new SmartKeylessProvider(() -> now, abyss, bordic);

    @Test
    public void switchesOnlyOnRateLimitAndReturnsToAbyssAfterCooldown() {
        assertEquals("ABYSS:first", smart.fetchPlayerDataResult("first").getValue());
        abyss.failure = FetchFailureReason.NETWORK_ERROR;
        assertEquals(abyss.failure, smart.fetchPlayerDataResult("second").getFailureReason());
        assertEquals(0, bordic.calls);

        abyss.failure = FetchFailureReason.RATE_LIMITED;
        assertEquals("BORDIC:third", smart.fetchPlayerDataResult("third").getValue());
        abyss.failure = null;
        now = 29_999L;
        assertEquals("BORDIC:fourth", smart.fetchPlayerDataResult("fourth").getValue());
        assertEquals(3, abyss.calls);
        now++;
        assertEquals("ABYSS:fifth", smart.fetchPlayerDataResult("fifth").getValue());
    }

    @Test
    public void bordicRateLimitDoesNotExtendAbyssCooldown() {
        abyss.failure = FetchFailureReason.RATE_LIMITED;
        smart.fetchPlayerDataResult("first");
        now = 20_000L;
        bordic.failure = FetchFailureReason.RATE_LIMITED;
        assertEquals(FetchFailureReason.RATE_LIMITED, smart.fetchPlayerDataResult("second").getFailureReason());
        assertEquals(FetchFailureReason.RATE_LIMITED, smart.fetchPlayerDataResult("third").getFailureReason());
        assertEquals(1, abyss.calls);
        assertEquals(2, bordic.calls);
        now = 30_000L;
        abyss.failure = null;
        assertEquals("ABYSS:fourth", smart.fetchPlayerDataResult("fourth").getValue());
    }

    private static final class Stub implements StatsProvider {
        final ProviderId id;
        FetchFailureReason failure;
        int calls;

        Stub(ProviderId id) {
            this.id = id;
        }

        @Override
        public ProviderId getProviderId() {
            return id;
        }

        @Override
        public ProviderResult<String> fetchPlayerDataResult(String uuid) {
            calls++;
            return failure == null
                ? ProviderResult.success(id.name() + ":" + uuid)
                : ProviderResult.failure(failure, "failed");
        }
    }
}
