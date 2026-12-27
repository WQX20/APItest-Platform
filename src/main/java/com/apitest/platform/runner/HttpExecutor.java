package com.apitest.platform.runner;

import java.io.ByteArrayOutputStream;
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
 * 支持 JSON 请求体与 multipart/form-data（文件上传）；响应统一按 UTF-8 读成字符串（二进制下载只看状态码与响应头）。
 */
public class HttpExecutor {

    /** multipart 的文件部件。 */
    public record FilePart(String filename, String contentType, byte[] content) {
    }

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
        return read(builder.build());
    }

    /**
     * 发送 multipart/form-data：fields 为文本字段，files 为文件部件（字段名 -> 部件）。
     */
    public HttpResult sendMultipart(String method, String url, Map<String, String> headers,
                                    Map<String, String> fields, Map<String, FilePart> files)
            throws IOException, InterruptedException {
        String boundary = "----ApiTestPlatform" + Long.toHexString(System.nanoTime());
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Map.Entry<String, String> field : fields.entrySet()) {
            writeText(out, "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"" + field.getKey() + "\"\r\n\r\n"
                    + field.getValue() + "\r\n");
        }
        for (Map.Entry<String, FilePart> file : files.entrySet()) {
            FilePart part = file.getValue();
            writeText(out, "--" + boundary + "\r\n"
                    + "Content-Disposition: form-data; name=\"" + file.getKey() + "\"; filename=\""
                    + part.filename() + "\"\r\n"
                    + "Content-Type: " + part.contentType() + "\r\n\r\n");
            out.write(part.content());
            writeText(out, "\r\n");
        }
        writeText(out, "--" + boundary + "--\r\n");

        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url)).timeout(requestTimeout);
        headers.forEach(builder::header);
        builder.header("Content-Type", "multipart/form-data; boundary=" + boundary);
        builder.method(method, HttpRequest.BodyPublishers.ofByteArray(out.toByteArray()));
        return read(builder.build());
    }

    private HttpResult read(HttpRequest request) throws IOException, InterruptedException {
        HttpResponse<String> response = client.send(request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        String body = response.body() == null ? "" : response.body();
        boolean truncated = false;
        if (body.length() > maxResponseChars) {
            body = body.substring(0, maxResponseChars);
            truncated = true;
        }
        return new HttpResult(response.statusCode(), body, response.headers().map(), truncated);
    }

    private static void writeText(ByteArrayOutputStream out, String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
    }
}
