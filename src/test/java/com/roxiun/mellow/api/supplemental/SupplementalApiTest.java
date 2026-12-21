package com.roxiun.mellow.api.supplemental;

import static com.roxiun.mellow.support.HttpResponses.*;
import static org.junit.Assert.*;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.Request;
import org.junit.Test;

public class SupplementalApiTest {

    @Test
    public void auroraLookupCachesSuccessAndFailureAndReturnsDefensiveCopies() throws IOException {
        AtomicInteger okCalls = new AtomicInteger();
        AuroraApi okApi = new AuroraApi(mockHttp(chain -> {
            okCalls.incrementAndGet();
            return response(chain.request(), 200, "{\"success\":true,\"data\":[{\"name\":\"Alpha\",\"distance\":0}]}");
        }));

        AuroraApi.AuroraResponse first = okApi.queryStats("beds", "100", 200, 5, "aurora-key");
        AuroraApi.AuroraResponse second = okApi.queryStats("beds", "100", 200, 5, "aurora-key");
        assertNotNull(first);
        assertEquals(1, first.data.size());
        assertEquals(1, okCalls.get());
        assertNotSame(first, second);
        assertNull(okApi.queryStats("beds", "100", 200, 5, ""));

        AtomicInteger failCalls = new AtomicInteger();
        AuroraApi failApi = new AuroraApi(mockHttp(chain -> {
            failCalls.incrementAndGet();
            return response(chain.request(), 500, "{}");
        }));
        assertNull(failApi.queryStats("beds", "100", 200, 5, "aurora-key"));
        assertNull(failApi.queryStats("beds", "100", 200, 5, "aurora-key"));
        assertEquals(1, failCalls.get());
    }

    @Test
    public void pingServiceSupportsAuroraKeylessAndLunaAuthenticatedEndpoints() throws IOException {
        AtomicReference<Request> auroraReq = new AtomicReference<>();
        PingService aurora = new PingService(PingService.Backend.AURORA, mockHttp(chain -> {
            auroraReq.set(chain.request());
            return response(chain.request(), 200, "{\"success\":true,\"data\":[{\"avg\":87}]}");
        }));
        assertEquals(87, aurora.fetchPingBlocking("compact-uuid", null));
        assertEquals("compact-uuid", auroraReq.get().url().queryParameter("uuid"));
        assertNull(auroraReq.get().url().queryParameter("key"));

        AtomicReference<Request> lunaReq = new AtomicReference<>();
        PingService luna = new PingService(PingService.Backend.LUNA, mockHttp(chain -> {
            lunaReq.set(chain.request());
            return response(chain.request(), 200, "{\"last_ping\":42}");
        }));
        assertEquals(-1, luna.fetchPingBlocking("uuid-1", " "));
        assertEquals(42, luna.fetchPingBlocking("uuid-1", "mykey"));
        assertEquals("LunaAPI-mykey", lunaReq.get().url().queryParameter("key"));
    }

    @Test
    public void auroraWinstreakFetchesKeylesslyCachesAndPinsPerMatch() throws IOException {
        AtomicReference<Request> req = new AtomicReference<>();
        AtomicInteger calls = new AtomicInteger();
        AuroraWinstreakService service = new AuroraWinstreakService(mockHttp(chain -> {
            calls.incrementAndGet();
            req.set(chain.request());
            return response(chain.request(), 200, "{\"winstreak\":42}");
        }));

        assertEquals(42, service.getOrFetch("compact-uuid"));
        assertEquals(42, service.getOrFetch("compact-uuid"));
        assertEquals(1, calls.get());
        assertEquals("compact-uuid", req.get().url().queryParameter("uuid"));
        assertNull(req.get().url().queryParameter("key"));

        service.pinForMatch("compact-uuid", 42);
        assertTrue(service.hasMatchWinstreak("compact-uuid"));
        service.clearMatch();
        assertFalse(service.hasMatchWinstreak("compact-uuid"));
        assertEquals(42, service.getCachedWinstreak("compact-uuid"));
        service.clearPlayer("compact-uuid");
        assertEquals(-1, service.getCachedWinstreak("compact-uuid"));
    }
}
