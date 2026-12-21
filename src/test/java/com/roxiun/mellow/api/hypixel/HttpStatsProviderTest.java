package com.roxiun.mellow.api.hypixel;

import static com.roxiun.mellow.support.HttpResponses.*;
import static org.junit.Assert.*;

import com.roxiun.mellow.api.FetchFailureReason;
import com.roxiun.mellow.api.ProviderResult;
import com.roxiun.mellow.net.MellowHttp;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import okhttp3.Request;
import org.junit.Test;

public class HttpStatsProviderTest {

    @Test
    public void propagatesRetryAfterOn429AndClassifiesTimeouts() {
        MellowHttp rateLimited = mockHttp(chain ->
            response(chain.request(), 429, "application/json", "{\"cause\":\"limit\"}", "45")
        );
        ProviderResult<String> limited = HttpStatsProvider.abyss(rateLimited).fetchPlayerDataResult("abc");
        assertFalse(limited.isSuccess());
        assertEquals(FetchFailureReason.RATE_LIMITED, limited.getFailureReason());
        assertEquals("45", limited.getRetryAfter());

        MellowHttp timeout = mockHttp(chain -> { throw new SocketTimeoutException("read timed out"); });
        ProviderResult<String> timedOut = HttpStatsProvider.bedlify(timeout).fetchPlayerDataResult("abc");
        assertEquals(FetchFailureReason.NETWORK_ERROR, timedOut.getFailureReason());
        assertEquals("timeout", timedOut.getError());
    }

    @Test
    public void bordicBatchNormalizesUuidKeysAndMarksMissingPlayers() throws Exception {
        AtomicReference<Request> captured = new AtomicReference<>();
        String body = "{\"00000000-0000-0000-0000-000000000001\":{\"success\":true,\"player\":{\"displayname\":\"Alpha\"}}}";
        MellowHttp http = mockHttp(chain -> {
            captured.set(chain.request());
            return response(chain.request(), 200, body);
        });
        Map<String, ProviderResult<String>> results = HttpStatsProvider.bordic(http).fetchBatch(
            new LinkedHashSet<>(Arrays.asList("00000000000000000000000000000001", "00000000000000000000000000000002"))
        );
        assertEquals("POST", captured.get().method());
        assertTrue(results.get("00000000000000000000000000000001").isSuccess());
        assertEquals(
            FetchFailureReason.NO_PLAYER_DATA,
            results.get("00000000000000000000000000000002").getFailureReason()
        );
    }

    @Test
    public void nadeshikoDecodesEmbeddedPlayerDataAndRejectsMissingScript() {
        String html = "<script>playerData = JSON.parse(decodeURIComponent(\"%7B%22name%22%3A%22Alex%22%7D\"))</script>";
        MellowHttp ok = mockHttp(chain -> response(chain.request(), 200, "text/html", html));
        ProviderResult<String> parsed = HttpStatsProvider.nadeshiko(ok).fetchPlayerDataResult("abc");
        assertTrue(parsed.isSuccess());
        assertEquals("{\"name\":\"Alex\"}", parsed.getValue());

        MellowHttp bad = mockHttp(chain -> response(chain.request(), 200, "text/html", "<html>no data</html>"));
        assertEquals(
            FetchFailureReason.PARSE_ERROR,
            HttpStatsProvider.nadeshiko(bad).fetchPlayerDataResult("abc").getFailureReason()
        );
    }
}
