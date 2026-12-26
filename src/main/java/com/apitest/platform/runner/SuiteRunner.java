package com.apitest.platform.runner;

import com.apitest.platform.casefile.Assertion;
import com.apitest.platform.casefile.CaseLoader;
import com.apitest.platform.casefile.TestCaseDefinition;
import com.apitest.platform.config.PlatformProperties;
import com.apitest.platform.openapi.ApiOperation;
import com.apitest.platform.openapi.OpenApiLoader;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.NullNode;

import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 读取用例、逐条执行、汇总报告。 */
public class SuiteRunner {

    private static final String UNIQUE_PLACEHOLDER = "{{unique}}";

    private final PlatformProperties properties;
    private final OpenApiLoader openApiLoader;
    private final CaseLoader caseLoader;
    private final HttpExecutor executor;
    private final ObjectMapper json = new ObjectMapper();

    private String studentToken;

    public SuiteRunner(PlatformProperties properties, OpenApiLoader openApiLoader,
                       CaseLoader caseLoader, HttpExecutor executor) {
        this.properties = properties;
        this.openApiLoader = openApiLoader;
        this.caseLoader = caseLoader;
        this.executor = executor;
    }

    /** 读出 OpenAPI 里的接口清单（供 CLI 概览或 REST 查询使用）。 */
    public List<ApiOperation> operations() throws IOException {
        return openApiLoader.load(properties.getOpenApiPath());
    }

    public RunReport runP0Suite() {
        List<CaseResult> results = new ArrayList<>();
        List<TestCaseDefinition> cases;
        try {
            cases = caseLoader.load(properties.getCasesPath());
        } catch (Exception e) {
            results.add(new CaseResult("加载用例文件", "FAIL", 0, String.valueOf(e.getMessage()), 0));
            return new RunReport(OffsetDateTime.now(), properties.getBaseUrl(), results);
        }

        String unique = Long.toString(System.currentTimeMillis(), 36);
        for (TestCaseDefinition testCase : cases) {
            results.add(execute(testCase, unique));
        }
        return new RunReport(OffsetDateTime.now(), properties.getBaseUrl(), results);
    }

    private CaseResult execute(TestCaseDefinition testCase, String unique) {
        long start = System.currentTimeMillis();
        try {
            Map<String, String> headers = new LinkedHashMap<>();
            String auth = testCase.authOrDefault();
            if ("student".equals(auth)) {
                String token = studentToken();
                if (token == null || token.isBlank()) {
                    return new CaseResult(testCase.name(), "SKIP", 0, "无法获取学生 token", elapsed(start));
                }
                headers.put("Authorization", "Bearer " + token);
            } else if (!"none".equals(auth)) {
                return new CaseResult(testCase.name(), "SKIP", 0, "暂不支持 auth=" + auth, elapsed(start));
            }

            String method = testCase.method() == null ? "GET" : testCase.method().toUpperCase();
            String url = properties.getBaseUrl() + testCase.path().replace(UNIQUE_PLACEHOLDER, unique);
            String payload = testCase.body() == null
                    ? null
                    : json.writeValueAsString(testCase.body()).replace(UNIQUE_PLACEHOLDER, unique);

            HttpExecutor.HttpResult response = executor.send(method, url, headers, payload);

            List<String> problems = new ArrayList<>();
            if (testCase.expectStatus() != null && response.status() != testCase.expectStatus()) {
                problems.add("状态码期望 " + testCase.expectStatus() + "，实际 " + response.status());
            }
            JsonNode bodyNode = parse(response.body());
            if (testCase.assertions() != null) {
                for (Assertion assertion : testCase.assertions()) {
                    Optional<String> failure = JsonAssertions.check(bodyNode, assertion);
                    failure.ifPresent(problems::add);
                }
            }

            String detail = problems.isEmpty()
                    ? "ok"
                    : String.join("; ", problems) + " | body=" + abbreviate(response.body());
            return new CaseResult(testCase.name(), problems.isEmpty() ? "PASS" : "FAIL",
                    response.status(), detail, elapsed(start));
        } catch (Exception e) {
            String message = e.getMessage() == null
                    ? e.getClass().getSimpleName()
                    : e.getClass().getSimpleName() + ": " + e.getMessage();
            if (e.getCause() != null && e.getCause().getMessage() != null) {
                message += " (" + e.getCause().getMessage() + ")";
            }
            return new CaseResult(testCase.name(), "FAIL", 0, message, elapsed(start));
        }
    }

    /** 懒加载：首次需要时注册一个唯一学生并登录拿 token（仅用于测试实例，不会碰开发库）。 */
    private String studentToken() throws IOException, InterruptedException {
        if (studentToken != null) {
            return studentToken;
        }
        String suffix = Long.toString(System.currentTimeMillis(), 36);
        String username = "p0_" + suffix;
        String password = "P0Passw0rd!" + suffix;

        Map<String, Object> registerBody = new LinkedHashMap<>();
        registerBody.put("username", username);
        registerBody.put("password", password);
        registerBody.put("name", "p0 student");
        executor.send("POST", properties.getBaseUrl() + "/api/auth/register",
                Map.of(), json.writeValueAsString(registerBody));

        Map<String, Object> loginBody = new LinkedHashMap<>();
        loginBody.put("username", username);
        loginBody.put("password", password);
        HttpExecutor.HttpResult login = executor.send("POST", properties.getBaseUrl() + "/api/auth/login",
                Map.of(), json.writeValueAsString(loginBody));

        studentToken = parse(login.body()).path("token").asText(null);
        return studentToken;
    }

    private JsonNode parse(String body) {
        if (body == null || body.isBlank()) {
            return NullNode.getInstance();
        }
        try {
            return json.readTree(body);
        } catch (Exception e) {
            return MissingNode.getInstance();
        }
    }

    private String abbreviate(String body) {
        if (body == null) {
            return "";
        }
        return body.length() > 200 ? body.substring(0, 200) + "..." : body;
    }

    private long elapsed(long start) {
        return System.currentTimeMillis() - start;
    }
}
