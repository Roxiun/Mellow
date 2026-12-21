package com.roxiun.mellow.api.tags;

import static com.roxiun.mellow.support.HttpResponses.*;
import static org.junit.Assert.*;

import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.net.MellowHttp;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.Request;
import org.junit.Test;

public class CoralApiTest {

    @Test
    public void fetchTagsUsesV3HeaderAuthAndFormatsBadgesAndErrors() throws Exception {
        AtomicReference<Request> captured = new AtomicReference<>();
        String okBody = "{\"uuid\":\"00000000000000000000000000000001\","
            + "\"tags\":[{\"tag_type\":\"confirmed_cheater\",\"reason\":\"Review confirmed\"}]}";
        CoralApi api = new CoralApi(
            mockHttp(chain -> {
                captured.set(chain.request());
                return response(chain.request(), 200, okBody);
            }),
            System::currentTimeMillis
        );

        List<PlayerTag> tags = api.fetchTags("00000000-0000-0000-0000-000000000001", "PlayerName", "secret-key");
        assertEquals(1, tags.size());
        assertEquals("Coral", tags.get(0).getSource());
        assertEquals("confirmed_cheater", tags.get(0).getType());
        assertTrue(tags.get(0).getText().contains("Confirmed Cheater"));
        assertTrue(tags.get(0).getText().contains("Review confirmed"));
        assertEquals("§8[§cCC§8]§r", tags.get(0).getIcon());
        assertEquals(
            "https://api.urchin.gg/v3/player/tags?player=00000000000000000000000000000001",
            captured.get().url().toString()
        );
        assertEquals("GET", captured.get().method());
        assertEquals("secret-key", captured.get().header("X-API-Key"));
        assertEquals("application/json", captured.get().header("Accept"));
        assertEquals(Mellow.NAME + "/" + Mellow.VERSION, captured.get().header("User-Agent"));
    }

    @Test
    public void fetchTagsEncodesUsernameFallbackRejectsEmptyKeyAndRedactsErrors() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<String> lastUrl = new AtomicReference<>();
        CoralApi api = new CoralApi(
            mockHttp(chain -> {
                calls.incrementAndGet();
                lastUrl.set(chain.request().url().toString());
                return response(chain.request(), 200, "{\"tags\":[]}");
            }),
            System::currentTimeMillis
        );

        try {
            api.fetchTags(null, "PlayerName", "   ");
            fail("Expected missing API key rejection");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("API key"));
        }
        assertEquals(0, calls.get());

        assertTrue(api.fetchTags("ERROR", "Player Name", "secret-key").isEmpty());
        assertEquals("https://api.urchin.gg/v3/player/tags?player=player+name", lastUrl.get());

        CoralApi errorApi = new CoralApi(
            mockHttp(chain -> response(chain.request(), 429, "{\"error\":\"rate limit for secret-key\"}")),
            System::currentTimeMillis
        );
        try {
            errorApi.fetchTags(null, "PlayerName", "secret-key");
            fail("Expected 429 failure");
        } catch (IOException e) {
            assertTrue(e.getMessage().contains("429"));
            assertTrue(e.getMessage().contains("[redacted]"));
            assertFalse(e.getMessage().contains("secret-key"));
        }
    }

    @Test
    public void batchSharesSingleLookupCacheNormalizesUuidsAndMarksOmittedPlayers() throws Exception {
        String first = "00000000000000000000000000000001";
        String firstDashed = "00000000-0000-0000-0000-000000000001";
        String missing = "00000000000000000000000000000002";
        AtomicInteger calls = new AtomicInteger();
        CoralApi api = new CoralApi(
            mockHttp(chain -> {
                calls.incrementAndGet();
                if ("POST".equals(chain.request().method())) {
                    return response(chain.request(), 200, "{\"players\":{\"" + first + "\":[]}}");
                }
                return response(chain.request(), 200, "{\"tags\":[]}");
            }),
            System::currentTimeMillis
        );

        Map<String, ProviderResult<List<PlayerTag>>> results = api.fetchBatch(
            new LinkedHashSet<>(Arrays.asList(first, missing)),
            "key"
        );
        assertTrue(results.get(first).isSuccess());
        assertFalse(results.get(missing).isSuccess());
        // Single lookup with dashed UUID hits the batch cache entry.
        assertTrue(api.fetchTags(firstDashed, null, "key").isEmpty());
        assertEquals(1, calls.get());

        // Clearing by compact UUID invalidates dashed lookup too.
        api.clearPlayer(first, null);
        assertTrue(api.fetchTags(firstDashed, null, "key").isEmpty());
        assertEquals(2, calls.get());

        // Missing key in batch fails without HTTP calls or cache pollution.
        Map<String, ProviderResult<List<PlayerTag>>> noKey = api.fetchBatch(Collections.singleton(first), " ");
        assertFalse(noKey.get(first).isSuccess());
        assertEquals(2, calls.get());
    }
}
