package com.roxiun.mellow.api.mojang;

import static com.roxiun.mellow.support.HttpResponses.mockHttp;
import static com.roxiun.mellow.support.HttpResponses.response;
import static org.junit.Assert.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import okhttp3.Request;
import org.junit.Test;

public class NameHistoryServiceTest {

    @Test
    public void mergesAndCachesHistoryAcrossSources() {
        AtomicInteger requestCount = new AtomicInteger();
        NameHistoryService service = new NameHistoryService(
            mockHttp(chain -> {
                Request request = chain.request();
                requestCount.incrementAndGet();
                String host = request.url().host();
                if ("api.ashcon.app".equals(host)) {
                    return response(
                        request,
                        200,
                        "application/json",
                        "{\"username_history\":[{\"username\":\"CurrentName\"},{\"username\":\"OldName\",\"changed_at\":\"2020-01-01T00:00:00Z\"}]}"
                    );
                }
                if ("laby.net".equals(host)) {
                    return response(
                        request,
                        200,
                        "application/json",
                        "{\"name_history\":[{\"name\":\"OldName\",\"changed_at\":\"2020-01-01T00:00:00Z\"},{\"name\":\"OlderName\"}]}"
                    );
                }
                if ("namemc.com".equals(host)) {
                    return response(request, 200, "text/html", "<div id=\"minecraft-names\"></div>");
                }
                return response(request, 404, "application/json", "{}");
            })
        );
        UUID uuid = UUID.fromString("00000000-0000-0000-0000-000000000001");

        List<NameHistoryService.NameEntry> first = service.getMergedHistory(uuid);
        List<NameHistoryService.NameEntry> second = service.getMergedHistory(uuid);

        assertEquals(3, first.size());
        assertEquals(3, second.size());
        assertNotSame(first, second);
        assertEquals(3, requestCount.get());
        assertEquals("2020-01-01", NameHistoryService.formatDate("2020-01-01T00:00:00Z"));
    }
}
