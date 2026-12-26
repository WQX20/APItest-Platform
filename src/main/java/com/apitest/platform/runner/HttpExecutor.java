package com.apitest.platform.runner;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * HTTP 执行器：基于 JDK 内置 HttpClient，带连接超时、读取超时与响应大小上限。
 */
public class HttpExecutor {

    public record HttpResult(int status, String body, Map<String, List<String>> headers, boolean truncated) {
        public String header(String name) {
            return headers.entrySet().stream()
                    .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                    .map(entry -> entry.getValue().isEmpty() ? "" : entry.getValue().get(0))
                    .findFirst()
                    .orElse(null);
        }
    }

    private final HttpClient client;
    private final Duration requestTimeout;
    private final int maxResponseChars;

    public HttpExecutor(int connectTimeoutSeconds, int requestTimeoutSeconds, int maxResponseChars) {
        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(connectTimeoutSeconds))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
        this.requestTimeout = Duration.ofSeconds(requestTimeoutSeconds);
        this.maxResponseChars = maxResponseChars;
    }

    public HttpResult send(String method, String url, Map<String, String> headers, String jsonBody)
            throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(requestTimeout);
        headers.forEach(builder::header);
        if (jsonBody == null) {
            builder.method(method, HttpRequest.BodyPublishers.noBody());
        } else {
            builder.header("Content-Type", "application/json; charset=utf-8");
            builder.method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        }

        HttpResponse<String> response = client.send(builder.build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        String body = response.body() == null ? "" : response.body();
        boolean truncated = false;
        if (body.length() > maxResponseChars) {
            body = body.substring(0, maxResponseChars);
            truncated = true;
        }
        return new HttpResult(response.statusCode(), body, response.headers().map(), truncated);
    }
}
