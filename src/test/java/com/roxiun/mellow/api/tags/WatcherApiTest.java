package com.roxiun.mellow.api.tags;

import static com.roxiun.mellow.support.HttpResponses.*;
import static org.junit.Assert.*;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.Request;
import org.junit.Test;

public class WatcherApiTest {

    private static final String RESPONSE = "{\"score\":{\"value\":5,\"mode\":\"add\"},\"tags\":["
        + "{\"icon\":\"mdi-account-cancel\",\"text\":\"BLATANT\",\"color\":16711680,"
        + "\"tooltip\":\"Blatant Cheater (Added by moderator)\\n- killaura, reach\"},"
        + "{\"text\":\"SNIPER\",\"color\":11141120,\"tooltip\":\"Sniper\"}]}";

    @Test
    public void usesQueryAuthWithDashedUuidAndSharesCacheAcrossSingleAndRoster() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        AtomicReference<Request> last = new AtomicReference<>();
        WatcherApi api = new WatcherApi(
            mockHttp(chain -> {
                calls.incrementAndGet();
                last.set(chain.request());
                return response(chain.request(), 200, RESPONSE);
            }),
            new AtomicLong()::get
        );

        List<PlayerTag> tags = api.fetchTags("A3F81C5D-72E6-4B09-B8D1-C4E7F2096A3B", "Player", " key+& ");
        assertEquals(
            "https://api.watchertag.com/api/v1/cubelify?key=key%2B%26&uuid=a3f81c5d-72e6-4b09-b8d1-c4e7f2096a3b",
            last.get().url().toString()
        );
        assertNull(last.get().header("X-API-Key"));
        assertEquals("§8[§4BC§8]§r", tags.get(0).getIcon());
        assertEquals("§8[§4S§8]§r", tags.get(1).getIcon());
        assertTrue(tags.get(0).getText().contains("killaura, reach"));
        assertFalse(tags.get(0).getText().contains("\n"));

        // Roster lookup with compact UUID reuses the same cache entry.
        String compact = "a3f81c5d72e64b09b8d1c4e7f2096a3b";
        assertEquals(2, api.fetchPlayers(Collections.singleton(compact), "key+&").get(compact).getValue().size());
        assertEquals(1, calls.get());

        // Username fallback encodes spaces cleanly.
        api.fetchTags("ERROR", "Player Name", "key");
        assertTrue(last.get().url().toString().endsWith("&ign=player+name"));
    }

    @Test
    public void errorsAndMalformedBodiesNeverReturnCleanAndNeverLeakSecretKey() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        WatcherApi emptyKeyApi = new WatcherApi(
            mockHttp(chain -> {
                calls.incrementAndGet();
                return response(chain.request(), 200, RESPONSE);
            }),
            new AtomicLong()::get
        );
        expectFailure(emptyKeyApi, "uuid", " ");
        assertEquals(0, calls.get());

        for (int status : new int[] { 401, 403, 404, 429, 500, 503 }) {
            AtomicInteger hits = new AtomicInteger();
            WatcherApi api = new WatcherApi(
                mockHttp(chain -> {
                    hits.incrementAndGet();
                    return response(chain.request(), status, "{\"error\":true}");
                }),
                new AtomicLong()::get
            );
            assertTrue(expectFailure(api, "uuid", "secret").contains(Integer.toString(status)));
            assertFalse(api.fetchPlayers(Collections.singleton("uuid"), "secret").get("uuid").isSuccess());
            assertEquals(1, hits.get());
        }

        for (String badBody : new String[] { "{}", "not json", "{\"tags\":[{}]}", "{\"error\":true,\"tags\":[]}" }) {
            WatcherApi api = new WatcherApi(
                mockHttp(chain -> response(chain.request(), 200, badBody)),
                new AtomicLong()::get
            );
            expectFailure(api, "uuid", "key");
        }
    }

    @Test
    public void rollingQuotaAndServerCooldownSurviveCacheClears() throws Exception {
        AtomicLong now = new AtomicLong();
        AtomicInteger calls = new AtomicInteger();
        AtomicInteger status = new AtomicInteger(200);
        WatcherApi api = new WatcherApi(
            mockHttp(chain -> {
                calls.incrementAndGet();
                return response(chain.request(), status.get(), "{\"tags\":[]}");
            }),
            now::get
        );

        for (int i = 0; i < 60; i++) {
            api.fetchTags("player" + i, null, "key");
        }
        api.clearCache();
        expectFailure(api, "sixty-first", "key");
        assertEquals(60, calls.get());

        now.set(60_001L);
        api.fetchTags("next", null, "key");
        assertEquals(61, calls.get());

        status.set(429);
        expectFailure(api, "server-limited", "key");
        api.clearCache();
        expectFailure(api, "another", "key");
        assertEquals(62, calls.get());

        status.set(200);
        api.fetchTags("another", null, "other-key");
        now.addAndGet(60_001L);
        api.clearCache();
        api.fetchTags("another", null, "key");
        assertEquals(64, calls.get());
    }

    private static String expectFailure(WatcherApi api, String id, String key) {
        try {
            api.fetchTags(id, null, key);
            fail("Expected failure");
            return "";
        } catch (IOException error) {
            assertFalse(error.getMessage().contains("secret"));
            return error.getMessage();
        }
    }
}
