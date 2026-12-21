package com.roxiun.mellow.api.hypixel;

import static com.roxiun.mellow.support.HttpResponses.mockHttp;
import static com.roxiun.mellow.support.HttpResponses.response;
import static org.junit.Assert.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.Request;
import org.junit.Test;

public class PlayerStatusServiceTest {

    @Test
    public void cachesResponsesUsingHypixelV2HeadersWhilePreservingRequestedUsername() {
        AtomicInteger requestCount = new AtomicInteger();
        PlayerStatusService service = new PlayerStatusService(
            mockHttp(chain -> {
                Request request = chain.request();
                requestCount.incrementAndGet();
                String host = request.url().host();
                String path = request.url().encodedPath();
                if ("api.hypixel.net".equals(host) && "/v2/status".equals(path)) {
                    assertEquals("hypixel-key", request.header("API-Key"));
                    return response(
                        request,
                        200,
                        "{\"success\":true,\"session\":{\"online\":true,\"gameType\":\"BEDWARS\",\"mode\":\"EIGHT_ONE\"}}"
                    );
                }
                if ("api.hypixel.net".equals(host) && "/v2/player".equals(path)) {
                    assertEquals("hypixel-key", request.header("API-Key"));
                    return response(request, 200, "{\"success\":true,\"player\":{\"lastLogin\":1700000000000}}");
                }
                if ("lunaaaa.net".equals(host)) {
                    assertEquals("Bearer LunaAPI-luna-key", request.header("Authorization"));
                    return response(request, 200, "{\"history\":[{\"message\":\"Queued lobby\",\"timestamp\":1700000000}]}");
                }
                return response(request, 404, "{}");
            })
        );
        UUID uuid = UUID.fromString("00000000-0000-0000-0000-000000000002");

        List<String> first = service.fetchStatusLines("Alpha", uuid, "hypixel-key", "luna-key", false, false);
        List<String> second = service.fetchStatusLines("Beta", uuid, "hypixel-key", "luna-key", false, false);

        assertEquals("§fAlpha", first.get(0));
        assertEquals("§fBeta", second.get(0));
        assertTrue(first.stream().anyMatch(line -> line.contains("§rStatus:")));
        assertTrue(first.stream().anyMatch(line -> line.startsWith("§7Last login: §f")));
        assertTrue(first.stream().anyMatch(line -> line.startsWith("§7Last lobby msg: §f\"Queued lobby\"")));
        assertEquals(3, requestCount.get());
    }

    @Test
    public void usesBordicCacheWhenKeylessProviderIsSelected() {
        AtomicInteger requestCount = new AtomicInteger();
        PlayerStatusService service = new PlayerStatusService(
            mockHttp(chain -> {
                Request request = chain.request();
                requestCount.incrementAndGet();
                assertEquals("api.bordic.xyz", request.url().host());
                assertEquals("/v3/cache/hypixel", request.url().encodedPath());
                assertEquals("00000000-0000-0000-0000-000000000003", request.url().queryParameter("uuid"));
                return response(
                    request,
                    200,
                    "{\"success\":true,\"lastUpdated\":1700000000000,\"player\":{\"displayname\":\"BordicPlayer\",\"stats\":{}}}"
                );
            })
        );
        UUID uuid = UUID.fromString("00000000-0000-0000-0000-000000000003");

        List<String> lines = service.fetchStatusLines("BordicPlayer", uuid, "", "", true, false);
        assertEquals("§fBordicPlayer", lines.get(0));
        assertTrue(lines.stream().anyMatch(line -> line.startsWith("§7Bordic cache updated: §f")));
        assertEquals(1, requestCount.get());
    }
}
