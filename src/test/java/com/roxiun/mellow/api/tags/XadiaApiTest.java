package com.roxiun.mellow.api.tags;

import static com.roxiun.mellow.support.HttpResponses.*;
import static org.junit.Assert.*;

import com.google.gson.JsonObject;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.net.MellowHttp;
import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.Request;
import org.junit.Test;

public class XadiaApiTest {

    private static final String RESPONSE = "{\"results\":[{\"query\":\"player\",\"found\":true,\"tags\":["
        + "{\"type\":\"sniper\",\"label\":\"Sniper\",\"reason\":\"Evidence\",\"verified\":true},"
        + "{\"type\":\"hacker\",\"label\":\"Hacker\",\"reason\":null,\"verified\":false},"
        + "{\"type\":\"possibly_cheating\",\"label\":\"Risky\",\"reason\":null,\"verified\":null}]}]}";

    @Test
    public void sendsAuthenticatedPostAndFormatsVerificationBadges() throws Exception {
        AtomicReference<Request> captured = new AtomicReference<>();
        AtomicReference<String> capturedBody = new AtomicReference<>();
        XadiaApi api = new XadiaApi(
            mockHttp(chain -> {
                captured.set(chain.request());
                capturedBody.set(requestBody(chain.request()));
                return response(chain.request(), 200, RESPONSE);
            }),
            System::currentTimeMillis
        );

        List<PlayerTag> tags = api.fetchTags("player", null, " key ", false);
        assertEquals("POST", captured.get().method());
        assertEquals("key", captured.get().header("X-API-Key"));
        JsonObject body = MellowHttp.parseJsonObject(capturedBody.get());
        assertEquals("player", body.getAsJsonArray("players").get(0).getAsString());
        assertFalse(body.get("verified_only").getAsBoolean());

        assertEquals(3, tags.size());
        assertTrue(tags.get(0).getText().contains("[Verified]"));
        assertEquals("§8[§4S§8]§r", tags.get(0).getIcon());
        assertTrue(tags.get(1).getText().contains("[Unverified]"));
        assertEquals("§8[§cH§8]§r", tags.get(1).getIcon());
        assertFalse(tags.get(2).getText().contains("[Unverified]"));
    }

    @Test
    public void cacheSeparatesKeysAndFiltersReturnsDefensiveCopiesAndSharesBatch() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        XadiaApi api = new XadiaApi(
            mockHttp(chain -> {
                calls.incrementAndGet();
                return response(chain.request(), 200, RESPONSE);
            }),
            System::currentTimeMillis
        );

        api.fetchTags(null, "Player", "key", false).clear();
        assertEquals(3, api.fetchTags(null, "player", "key", false).size());
        assertEquals(1, calls.get());

        api.fetchTags(null, "player", "key", true);
        api.fetchTags(null, "player", "other-key", true);
        assertEquals(3, calls.get());

        api.clearPlayer(null, "PLAYER");
        Map<String, ProviderResult<List<PlayerTag>>> batch = api.fetchBatch(
            new LinkedHashSet<>(Arrays.asList("player", "omitted")),
            "key",
            true
        );
        assertTrue(batch.get("player").isSuccess());
        assertFalse(batch.get("omitted").isSuccess());
        assertEquals(3, api.fetchTags(null, "player", "key", true).size());
        assertEquals(4, calls.get());
    }

    @Test
    public void unknownPlayersAreEmptyWhileHttpAndMalformedErrorsPropagateAndRetryAfterClear() throws Exception {
        for (String okBody : Arrays.asList("{\"results\":[{\"found\":false}]}", "{\"results\":[{\"found\":true,\"tags\":[]}]}")) {
            XadiaApi okApi = new XadiaApi(mockHttp(chain -> response(chain.request(), 200, okBody)), System::currentTimeMillis);
            assertTrue(okApi.fetchTags(null, "player", "key", false).isEmpty());
        }

        for (int status : new int[] { 401, 403, 429, 502, 200 }) {
            AtomicInteger calls = new AtomicInteger();
            XadiaApi errApi = new XadiaApi(
                mockHttp(chain -> {
                    calls.incrementAndGet();
                    return response(chain.request(), status, "{\"results\":[]}");
                }),
                System::currentTimeMillis
            );
            for (int i = 0; i < 2; i++) {
                try {
                    errApi.fetchTags(null, "player", "key", false);
                    fail("Expected IOException");
                } catch (IOException expected) {
                    if (status != 200) {
                        assertTrue(expected.getMessage().contains(Integer.toString(status)));
                    }
                }
            }
            assertEquals(1, calls.get());
            errApi.clearCache();
            try {
                errApi.fetchTags(null, "player", "key", false);
                fail("Expected IOException after clear");
            } catch (IOException expected) {
            }
            assertEquals(2, calls.get());
        }
    }
}
