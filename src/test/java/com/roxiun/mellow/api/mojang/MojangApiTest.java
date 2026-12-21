package com.roxiun.mellow.api.mojang;

import static com.roxiun.mellow.support.HttpResponses.*;
import static org.junit.Assert.*;

import com.roxiun.mellow.net.MellowHttp;
import com.roxiun.mellow.net.RateLimiter;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;

public class MojangApiTest {

    @Test
    public void fetchUuidUsesProvidersInPriorityOrderAndCachesSuccess() {
        String[] endpoints = {
            "https://mowojang.seraph.si/Notch",
            "https://mowojang.matdoes.dev/Notch",
            "https://api.minecraftservices.com/minecraft/profile/lookup/name/Notch",
            "https://api.minetools.eu/uuid/Notch"
        };
        for (int successfulProvider = 0; successfulProvider < endpoints.length; successfulProvider++) {
            final int successIndex = successfulProvider;
            AtomicInteger calls = new AtomicInteger();
            MellowHttp http = mockHttp(chain -> {
                int index = calls.getAndIncrement();
                assertEquals(endpoints[index], chain.request().url().toString());
                return index == successIndex
                    ? response(chain.request(), 200, "{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\"}")
                    : response(chain.request(), 503, "");
            });
            MojangApi api = new MojangApi(http, MojangApi.createDefaultPrimaryLimiter());
            assertEquals("069a79f444e94726a5befca90e38aaf5", api.fetchUUID("Notch"));
            assertEquals("069a79f444e94726a5befca90e38aaf5", api.fetchUUID("notch"));
            assertEquals(successIndex + 1, calls.get());
        }
    }

    @Test
    public void fetchUuidCachesAuthoritativeNotFoundAndCompleteFallbackFailure() {
        AtomicInteger notFoundCalls = new AtomicInteger();
        MojangApi notFoundApi = new MojangApi(
            mockHttp(chain -> {
                notFoundCalls.incrementAndGet();
                return response(chain.request(), 404, "");
            }),
            MojangApi.createDefaultPrimaryLimiter()
        );
        assertEquals("ERROR", notFoundApi.fetchUUID("MissingPlayer"));
        assertEquals("ERROR", notFoundApi.fetchUUID("missingplayer"));
        assertEquals(3, notFoundCalls.get());

        AtomicInteger errorCalls = new AtomicInteger();
        MojangApi errorApi = new MojangApi(
            mockHttp(chain -> {
                errorCalls.incrementAndGet();
                return response(chain.request(), 503, "");
            }),
            MojangApi.createDefaultPrimaryLimiter()
        );
        assertEquals("ERROR", errorApi.fetchUUID("UnavailablePlayer"));
        assertEquals("ERROR", errorApi.fetchUUID("unavailableplayer"));
        assertEquals(4, errorCalls.get());
    }

    @Test
    public void primary429SkipsMowojangDuringCooldownAndFallsBackImmediately() {
        AtomicLong now = new AtomicLong(1_000L);
        RateLimiter primaryLimiter = RateLimiter.slidingWindow(100, 60_000L, 60_000L, 60_000L, 600_000L, now::get);
        AtomicInteger primaryHits = new AtomicInteger();
        MojangApi api = new MojangApi(
            mockHttp(chain -> {
                String url = chain.request().url().toString();
                if (url.startsWith("https://mowojang.seraph.si/")) {
                    primaryHits.incrementAndGet();
                    return response(chain.request(), 429, "application/json", "", "90");
                }
                return response(chain.request(), 200, "{\"id\":\"069a79f444e94726a5befca90e38aaf5\"}");
            }),
            primaryLimiter
        );
        assertEquals("069a79f444e94726a5befca90e38aaf5", api.fetchUUID("First"));
        assertEquals("069a79f444e94726a5befca90e38aaf5", api.fetchUUID("Second"));
        assertEquals(1, primaryHits.get());
    }
}
