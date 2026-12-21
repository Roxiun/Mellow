package com.roxiun.mellow.net;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.roxiun.mellow.Mellow;
import com.roxiun.mellow.util.ChatUtils;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * Shared OkHttp transport for the entire mod.
 * Provides HTTP/2, connection pooling, keep-alive, transparent gzip, consistent timeouts,
 * and Retry-After extraction without creating per-service connection pools.
 */
public final class MellowHttp {

    private static final MediaType JSON_MEDIA_TYPE = MediaType.parse("application/json");
    private static final MellowHttp DEFAULT = new MellowHttp(
        new OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .writeTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    );

    private final OkHttpClient client;
    private final OkHttpClient noRedirectClient;

    public MellowHttp(OkHttpClient client) {
        this.client = client == null ? DEFAULT.client : client;
        this.noRedirectClient = this.client.newBuilder().followRedirects(false).build();
    }

    public static MellowHttp shared() {
        return DEFAULT;
    }

    public OkHttpClient client() {
        return client;
    }

    public static String defaultUserAgent() {
        return Mellow.NAME + "/" + Mellow.VERSION;
    }

    public static String urlEncode(String value) {
        if (value == null) {
            return "";
        }
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 unavailable", e);
        }
    }

    public HttpResponse get(String url) throws IOException {
        return get(url, defaultUserAgent(), Collections.emptyMap(), true);
    }

    public HttpResponse get(String url, String userAgent, Map<String, String> headers, boolean followRedirects)
        throws IOException {
        return execute(buildRequest(url, userAgent, headers, null), followRedirects);
    }

    public HttpResponse postJson(
        String url,
        String userAgent,
        Map<String, String> headers,
        String jsonBody,
        boolean followRedirects
    ) throws IOException {
        byte[] bytes = (jsonBody == null ? "{}" : jsonBody).getBytes(StandardCharsets.UTF_8);
        RequestBody body = RequestBody.create(JSON_MEDIA_TYPE, bytes);
        return execute(buildRequest(url, userAgent, headers, body), followRedirects);
    }

    private Request buildRequest(
        String url,
        String userAgent,
        Map<String, String> headers,
        RequestBody body
    ) {
        Request.Builder builder = new Request.Builder()
            .url(url)
            .header("Accept", "application/json");
        if (userAgent != null && !userAgent.isEmpty()) {
            builder.header("User-Agent", userAgent);
        }
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    builder.header(entry.getKey(), entry.getValue());
                }
            }
        }
        if (body != null) {
            builder.post(body);
        }
        return builder.build();
    }

    private HttpResponse execute(Request request, boolean followRedirects) throws IOException {
        OkHttpClient active = followRedirects ? client : noRedirectClient;
        try (Response response = active.newCall(request).execute()) {
            ResponseBody body = response.body();
            String payload = body == null ? "" : body.string();
            return new HttpResponse(response.code(), payload, response.header("Retry-After"));
        }
    }

    public static JsonElement parseJson(String text) {
        return new JsonParser().parse(text);
    }

    public static JsonObject parseJsonObject(String text) {
        return parseJson(text).getAsJsonObject();
    }

    /** Extracts a sanitized error message from a JSON error body, redacting any supplied API key. */
    public static String extractErrorDetail(String responseBody, String apiKeyToRedact) {
        if (responseBody == null || responseBody.isEmpty() || apiKeyToRedact == null) {
            return "";
        }
        try {
            JsonObject body = parseJsonObject(responseBody);
            JsonElement error = body.has("message") ? body.get("message") : body.get("error");
            if (error == null || !error.isJsonPrimitive() || !error.getAsJsonPrimitive().isString()) {
                return "";
            }
            String detail = ChatUtils.sanitizeSingleLine(error.getAsString());
            if (!apiKeyToRedact.isEmpty()) {
                detail = detail.replace(apiKeyToRedact, "[redacted]");
            }
            return detail.isEmpty() ? "" : ": " + detail;
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    public static final class HttpResponse {
        private final int statusCode;
        private final String body;
        private final String retryAfter;

        public HttpResponse(int statusCode, String body, String retryAfter) {
            this.statusCode = statusCode;
            this.body = body == null ? "" : body;
            this.retryAfter = retryAfter;
        }

        public int statusCode() {
            return statusCode;
        }

        public String body() {
            return body;
        }

        public String retryAfter() {
            return retryAfter;
        }

        public boolean isSuccessful() {
            return statusCode >= 200 && statusCode < 300;
        }
    }
}
