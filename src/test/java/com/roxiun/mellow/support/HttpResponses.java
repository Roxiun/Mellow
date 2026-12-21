package com.roxiun.mellow.support;

import com.roxiun.mellow.net.MellowHttp;
import java.io.IOException;
import okhttp3.Interceptor;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Protocol;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;
import okio.Buffer;

public final class HttpResponses {

    private HttpResponses() {}

    public static MellowHttp mockHttp(Interceptor interceptor) {
        return new MellowHttp(new OkHttpClient.Builder().addInterceptor(interceptor).build());
    }

    public static Response response(Request request, String body) {
        return response(request, 200, body);
    }

    public static Response response(Request request, int code, String body) {
        return response(request, code, "application/json", body, null);
    }

    public static Response response(Request request, int code, String contentType, String body) {
        return response(request, code, contentType, body, null);
    }

    public static Response response(
        Request request,
        int code,
        String contentType,
        String body,
        String retryAfter
    ) {
        Response.Builder builder = new Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(code == 200 ? "OK" : "Error")
            .body(ResponseBody.create(MediaType.parse(contentType), body == null ? "" : body));
        if (retryAfter != null) {
            builder.header("Retry-After", retryAfter);
        }
        return builder.build();
    }

    public static String requestBody(Request request) throws IOException {
        if (request == null || request.body() == null) {
            return "";
        }
        Buffer buffer = new Buffer();
        request.body().writeTo(buffer);
        return buffer.readUtf8();
    }
}
