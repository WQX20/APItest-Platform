package com.apitest.platform.runner;

import com.apitest.platform.casefile.CaseLoader;
import com.apitest.platform.config.PlatformProperties;
import com.apitest.platform.openapi.OpenApiLoader;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 套件执行链路单测：用 JDK 内置 HttpServer 起桩服务，不联网。 */
class SuiteRunnerChainTest {

    private static final String CHAIN_CASES = """
            cases:
              - name: SESSION-01 创建会话
                method: POST
                path: /api/quizzes/session/create
                body:
                  topic: pulse-water-suppression
                  count: 3
                expectStatus: 200
                extract:
                  sessionId: sessionId
                assertions:
                  - path: total
                    expected: 3
              - name: SESSION-02 读取会话
                method: GET
                path: /api/quizzes/session/{{sessionId}}
                expectStatus: 200
                assertions:
                  - path: questions.length
                    expected: 3
              - name: SESSION-03 提交会话
                method: POST
                path: /api/quizzes/session/{{sessionId}}/submit
                body:
                  answers: {}
                expectStatus: 200
                assertions:
                  - path: submittedAt
                    exists: true
            """;

    private static final String EXTRACT_MISSING_CASES = """
            cases:
              - name: TCH-03 教师查看作业
                method: GET
                path: /api/teacher/assignments
                auth: teacher
                expectStatus: 200
                extract:
                  assignmentId: assignments[0].id
                assertions:
                  - path: success
                    expected: true
              - name: TCH-04 教师查看提交
                method: GET
                path: /api/teacher/assignments/{{assignmentId}}/submissions
                auth: teacher
                expectStatus: 200
            """;

    private static final String TWO_TEACHER_CASES = """
            cases:
              - name: TCH-06 教师查看学生
                method: GET
                path: /api/teacher/students
                auth: teacher
                expectStatus: 200
              - name: TCH-01 教师查看课程资源
                method: GET
                path: /api/teacher/students
                auth: teacher
                expectStatus: 200
            """;

    private HttpServer server;
    private final List<String> requestedPaths = Collections.synchronizedList(new ArrayList<>());
    private final AtomicInteger teacherLoginCalls = new AtomicInteger();
    private volatile boolean healthy = true;
    private volatile String multipartContentType;
    private volatile String multipartBody;

    @TempDir
    Path tempDir;

    @BeforeEach
    void startStubServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/health", exchange -> {
            requestedPaths.add("/health");
            if (healthy) {
                respond(exchange, 200, "{\"status\":\"OK\",\"database\":\"connected\"}");
            } else {
                respond(exchange, 200, "{\"status\":\"DOWN\",\"database\":\"disconnected\"}");
            }
        });
        server.createContext("/api/auth/register", exchange -> respond(exchange, 201, "{\"success\":true}"));
        server.createContext("/api/auth/login", exchange -> {
            String body = drain(exchange);
            if (body.contains("teacher_user")) {
                teacherLoginCalls.incrementAndGet();
                respond(exchange, 200, "{\"success\":true,\"token\":\"teacher-token\"}");
            } else {
                respond(exchange, 200, "{\"success\":true,\"token\":\"student-token\"}");
            }
        });
        server.createContext("/api/quizzes/session/create", exchange -> {
            requestedPaths.add("/api/quizzes/session/create");
            drain(exchange);
            respond(exchange, 200, "{\"success\":true,\"sessionId\":\"sid-123\",\"total\":3}");
        });
        server.createContext("/api/quizzes/session/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            requestedPaths.add(path);
            drain(exchange);
            if (path.endsWith("/submit")) {
                respond(exchange, 200, "{\"success\":true,\"submittedAt\":1798359543758}");
            } else {
                respond(exchange, 200,
                        "{\"success\":true,\"sessionId\":\"sid-123\",\"questions\":[{},{},{}],\"remainSeconds\":600}");
            }
        });
        server.createContext("/api/teacher/assignments", exchange -> {
            requestedPaths.add(exchange.getRequestURI().getPath());
            respond(exchange, 200, "{\"success\":true,\"assignments\":[]}");
        });
        server.createContext("/api/teacher/students", exchange -> {
            requestedPaths.add(exchange.getRequestURI().getPath());
            respond(exchange, 200, "{\"success\":true,\"students\":[]}");
        });
        server.createContext("/api/upload", exchange -> {
            multipartContentType = exchange.getRequestHeaders().getFirst("Content-Type");
            multipartBody = drain(exchange);
            respond(exchange, 201, "{\"success\":true,\"file\":{\"name\":\"p1.pdf\"}}");
        });
        server.createContext("/api/download", exchange -> {
            exchange.getResponseHeaders().add("Content-Disposition", "attachment; filename=\"p1.pdf\"");
            exchange.getResponseHeaders().add("Content-Type", "application/pdf");
            respond(exchange, 200, "binary-body");
        });
        server.start();
    }

    @AfterEach
    void stopStubServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void healthGateMarksRunEnvUnavailableAndSkipsAllCases() throws Exception {
        healthy = false;

        RunReport report = runner(CHAIN_CASES, "", "").runP0Suite();

        assertEquals(RunReport.STATUS_ENV_UNAVAILABLE, report.runStatus());
        assertFalse(report.environmentAvailable());
        assertEquals(1, report.results().size());
        assertEquals("环境探活", report.results().get(0).name());
        assertEquals("FAIL", report.results().get(0).status());
        assertTrue(report.environmentDetail().contains("database=disconnected"));
        assertFalse(requestedPaths.contains("/api/quizzes/session/create"));
    }

    @Test
    void extractedSessionIdIsRenderedIntoFollowingCases() throws Exception {
        RunReport report = runner(CHAIN_CASES, "", "").runP0Suite();

        assertEquals(RunReport.STATUS_OK, report.runStatus());
        assertEquals(3, report.results().size());
        report.results().forEach(result -> assertEquals("PASS", result.status(), result.detail()));
        assertTrue(requestedPaths.contains("/api/quizzes/session/sid-123"));
        assertTrue(requestedPaths.contains("/api/quizzes/session/sid-123/submit"));
    }

    @Test
    void missingExtractSkipsDependentCaseInsteadOfFailing() throws Exception {
        RunReport report = runner(EXTRACT_MISSING_CASES, "teacher_user", "teacher_pass").runP0Suite();

        assertEquals(RunReport.STATUS_OK, report.runStatus());
        assertEquals(2, report.results().size());
        assertEquals("PASS", report.results().get(0).status(), report.results().get(0).detail());
        assertTrue(report.results().get(0).detail().contains("未提取到 assignmentId"));
        assertEquals("SKIP", report.results().get(1).status());
        assertTrue(report.results().get(1).detail().contains("assignmentId"));
        assertFalse(requestedPaths.stream().anyMatch(path -> path.contains("submissions")));
    }

    @Test
    void teacherCasesAreSkippedWhenCredentialsAreMissing() throws Exception {
        RunReport report = runner(TWO_TEACHER_CASES, "", "").runP0Suite();

        assertEquals(2, report.results().size());
        report.results().forEach(result -> {
            assertEquals("SKIP", result.status());
            assertTrue(result.detail().contains("NMR_TEACHER_USERNAME"));
        });
        assertEquals(0, teacherLoginCalls.get());
        assertFalse(requestedPaths.contains("/api/teacher/students"));
    }

    @Test
    void teacherLoginHappensOnceForMultipleTeacherCases() throws Exception {
        RunReport report = runner(TWO_TEACHER_CASES, "teacher_user", "teacher_pass").runP0Suite();

        assertEquals(2, report.results().size());
        report.results().forEach(result -> assertEquals("PASS", result.status(), result.detail()));
        assertEquals(1, teacherLoginCalls.get());
    }

    private static final String MULTIPART_CASES = """
            cases:
              - name: UPLOAD-01 multipart 上传
                method: POST
                path: /api/upload
                form:
                  chapterId: "1"
                  title: p1 资源 {{unique}}
                multipart:
                  file:
                    filename: p1-resource.pdf
                    contentType: application/pdf
                    content: "%PDF-1.4 test {{unique}}"
                expectStatus: 201
                assertions:
                  - path: file.name
                    expected: p1.pdf
            """;

    private static final String HEADER_CASES = """
            cases:
              - name: DOWNLOAD-01 断言响应头
                method: GET
                path: /api/download
                expectStatus: 200
                expectHeaders:
                  Content-Disposition: attachment
                  Content-Type: application/pdf
              - name: DOWNLOAD-02 响应头不匹配应失败
                method: GET
                path: /api/download
                expectStatus: 200
                expectHeaders:
                  Content-Disposition: inline
            """;

    @Test
    void multipartUploadSendsFieldsAndFile() throws Exception {
        RunReport report = runner(MULTIPART_CASES, "", "").runP0Suite();

        assertEquals("PASS", report.results().get(0).status(), report.results().get(0).detail());
        assertTrue(multipartContentType.startsWith("multipart/form-data; boundary="));
        assertTrue(multipartBody.contains("name=\"chapterId\""));
        assertTrue(multipartBody.contains("p1 资源 "));
        assertTrue(multipartBody.contains("name=\"file\"; filename=\"p1-resource.pdf\""));
        assertTrue(multipartBody.contains("Content-Type: application/pdf"));
        assertTrue(multipartBody.contains("%PDF-1.4 test "));
        assertFalse(multipartBody.contains("{{unique}}"));
    }

    @Test
    void expectHeadersMatchesSubstringsAndFailsWhenMissing() throws Exception {
        RunReport report = runner(HEADER_CASES, "", "").runP0Suite();

        assertEquals("PASS", report.results().get(0).status(), report.results().get(0).detail());
        assertEquals("FAIL", report.results().get(1).status());
        assertTrue(report.results().get(1).detail().contains("Content-Disposition"));
    }

    private SuiteRunner runner(String casesYaml, String teacherUser, String teacherPass) throws IOException {
        Path casesFile = tempDir.resolve("cases-" + System.nanoTime() + ".yaml");
        Files.writeString(casesFile, casesYaml, StandardCharsets.UTF_8);

        PlatformProperties properties = new PlatformProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setCasesPath(casesFile.toString());
        properties.setTeacherUsername(teacherUser);
        properties.setTeacherPassword(teacherPass);
        return new SuiteRunner(properties, new OpenApiLoader(), new CaseLoader(),
                new HttpExecutor(2, 5, 200000));
    }

    private static String drain(HttpExchange exchange) throws IOException {
        return new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}
