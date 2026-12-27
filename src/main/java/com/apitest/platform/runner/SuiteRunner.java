package com.apitest.platform.runner;

import com.apitest.platform.casefile.Assertion;
import com.apitest.platform.casefile.CaseLoader;
import com.apitest.platform.casefile.TestCaseDefinition;
import com.apitest.platform.config.PlatformProperties;
import com.apitest.platform.coverage.CoverageAnalyzer;
import com.apitest.platform.coverage.CoverageReport;
import com.apitest.platform.openapi.ApiOperation;
import com.apitest.platform.openapi.OpenApiLoader;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.NullNode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 读取用例、逐条执行、汇总报告。 */
public class SuiteRunner {

    /** 运行器自动注册的学生凭据，作为内置变量暴露给用例（{{studentUsername}} / {{studentPassword}}）。 */
    public static final String STUDENT_USERNAME_VAR = "studentUsername";
    public static final String STUDENT_PASSWORD_VAR = "studentPassword";

    private final PlatformProperties properties;
    private final OpenApiLoader openApiLoader;
    private final CaseLoader caseLoader;
    private final HttpExecutor executor;
    private final ObjectMapper json = new ObjectMapper();

    private String studentToken;
    private String studentUsername;
    private String studentPassword;
    private String teacherToken;
    private boolean teacherLoginAttempted;
    private String teacherSkipReason;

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

    /** 读出所有用例文件里的全部用例（供覆盖率统计使用）。 */
    public List<TestCaseDefinition> cases() throws IOException {
        List<TestCaseDefinition> all = new ArrayList<>();
        for (CaseLoader.CaseFile file : caseFiles()) {
            all.addAll(file.cases());
        }
        return all;
    }

    private List<CaseLoader.CaseFile> caseFiles() throws IOException {
        List<CaseLoader.CaseFile> files = new ArrayList<>();
        for (String location : properties.effectiveCasesPaths()) {
            files.add(caseLoader.loadFile(location));
        }
        return files;
    }

    /** 契约接口 × 用例的覆盖情况；tier 为空表示不按 tier 过滤。 */
    public CoverageReport coverage(String tier) throws IOException {
        return CoverageAnalyzer.analyze(operations(), cases(), tier);
    }

    /** 跑默认套件（p0）。 */
    public RunReport runP0Suite() {
        return runSuite("p0");
    }

    /** 按套件名跑一轮：只执行 YAML 顶层 suite 匹配的用例文件；suite 为空时用 platform.case-suite。 */
    public RunReport runSuite(String suite) {
        String target = suite == null || suite.isBlank() ? properties.getCaseSuite() : suite.trim();
        OffsetDateTime startedAt = OffsetDateTime.now();
        if (properties.isHealthCheckOnRun()) {
            String environmentProblem = probeEnvironment();
            if (environmentProblem != null) {
                CaseResult envResult = new CaseResult("环境探活", "FAIL", 0, environmentProblem, 0);
                return new RunReport(startedAt, properties.getBaseUrl(),
                        RunReport.STATUS_ENV_UNAVAILABLE, environmentProblem, List.of(envResult));
            }
        }

        List<CaseResult> results = new ArrayList<>();
        List<TestCaseDefinition> cases;
        try {
            cases = caseFiles().stream()
                    .filter(file -> file.suite().equalsIgnoreCase(target))
                    .flatMap(file -> file.cases().stream())
                    .toList();
        } catch (Exception e) {
            results.add(new CaseResult("加载用例文件", "FAIL", 0, String.valueOf(e.getMessage()), 0));
            return new RunReport(startedAt, properties.getBaseUrl(), RunReport.STATUS_OK, null, results);
        }
        if (cases.isEmpty()) {
            results.add(new CaseResult("加载用例套件 " + target, "FAIL", 0,
                    "没有找到 suite=" + target + " 的用例（检查 platform.cases-paths 与 YAML 顶层 suite）", 0));
            return new RunReport(startedAt, properties.getBaseUrl(), RunReport.STATUS_OK, null, results);
        }

        String unique = Long.toString(System.currentTimeMillis(), 36);
        Map<String, String> vars = new LinkedHashMap<>();
        for (TestCaseDefinition testCase : cases) {
            results.add(execute(testCase, unique, vars));
        }
        return new RunReport(startedAt, properties.getBaseUrl(), RunReport.STATUS_OK, null, results);
    }

    /** 前置探活：GET /health 要求 200 + status=OK + database=connected；返回 null 表示环境可用。 */
    private String probeEnvironment() {
        try {
            HttpExecutor.HttpResult health = executor.send("GET", properties.getBaseUrl() + "/health",
                    Map.of(), null);
            if (health.status() != 200) {
                return "环境探活失败：GET /health 返回 HTTP " + health.status()
                        + " | body=" + abbreviate(health.body());
            }
            JsonNode node = parse(health.body());
            String status = node.path("status").asText("");
            String database = node.path("database").asText("");
            if (!"OK".equals(status) || !"connected".equals(database)) {
                return "环境探活失败：/health 返回 status=" + status + ", database=" + database;
            }
            return null;
        } catch (Exception e) {
            return "环境探活失败：" + describeError(e);
        }
    }

    private CaseResult execute(TestCaseDefinition testCase, String unique, Map<String, String> vars) {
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
                if (studentUsername != null) {
                    vars.put(STUDENT_USERNAME_VAR, studentUsername);
                    vars.put(STUDENT_PASSWORD_VAR, studentPassword);
                }
            } else if ("teacher".equals(auth)) {
                String token = teacherToken();
                if (token == null || token.isBlank()) {
                    return new CaseResult(testCase.name(), "SKIP", 0,
                            teacherSkipReason == null ? "无法获取教师 token" : teacherSkipReason, elapsed(start));
                }
                headers.put("Authorization", "Bearer " + token);
            } else if (!"none".equals(auth)) {
                return new CaseResult(testCase.name(), "SKIP", 0, "暂不支持 auth=" + auth, elapsed(start));
            }

            Optional<String> unset = firstUnsetVariable(testCase, vars);
            if (unset.isPresent()) {
                return new CaseResult(testCase.name(), "SKIP", 0,
                        "变量 {{" + unset.get() + "}} 未就绪（前置用例未产出或未执行）", elapsed(start));
            }

            String method = testCase.method() == null ? "GET" : testCase.method().toUpperCase();
            String url = properties.getBaseUrl() + TemplateVars.render(testCase.path(), unique, vars);

            HttpExecutor.HttpResult response;
            if (testCase.isMultipart()) {
                Map<String, String> fields = new LinkedHashMap<>();
                testCase.formOrEmpty().forEach((key, value) -> fields.put(key, TemplateVars.render(value, unique, vars)));
                Map<String, HttpExecutor.FilePart> files = new LinkedHashMap<>();
                testCase.multipartOrEmpty().forEach((key, file) -> files.put(key, new HttpExecutor.FilePart(
                        file.filename(), file.contentType(),
                        TemplateVars.render(file.content(), unique, vars).getBytes(StandardCharsets.UTF_8))));
                response = executor.sendMultipart(method, url, headers, fields, files);
            } else {
                String payload = testCase.body() == null
                        ? null
                        : json.writeValueAsString(TemplateVars.renderObject(testCase.body(), unique, vars));
                response = executor.send(method, url, headers, payload);
            }

            List<String> problems = new ArrayList<>();
            if (testCase.expectStatus() != null && response.status() != testCase.expectStatus()) {
                problems.add("状态码期望 " + testCase.expectStatus() + "，实际 " + response.status());
            }
            testCase.expectHeadersOrEmpty().forEach((headerName, expected) -> {
                String actual = response.header(headerName);
                if (actual == null || !actual.toLowerCase().contains(expected.toLowerCase())) {
                    problems.add("响应头 " + headerName + " 期望包含 " + expected + "，实际 " + actual);
                }
            });
            JsonNode bodyNode = parse(response.body());
            if (testCase.assertions() != null) {
                for (Assertion assertion : testCase.assertions()) {
                    Optional<String> failure = JsonAssertions.check(bodyNode, assertion);
                    failure.ifPresent(problems::add);
                }
            }

            List<String> notes = new ArrayList<>();
            if (problems.isEmpty()) {
                extractVariables(testCase, bodyNode, vars, notes);
            }

            String detail;
            if (!problems.isEmpty()) {
                detail = String.join("; ", problems) + " | body=" + abbreviate(response.body());
            } else if (!notes.isEmpty()) {
                detail = "ok（" + String.join("; ", notes) + "）";
            } else {
                detail = "ok";
            }
            return new CaseResult(testCase.name(), problems.isEmpty() ? "PASS" : "FAIL",
                    response.status(), detail, elapsed(start));
        } catch (Exception e) {
            return new CaseResult(testCase.name(), "FAIL", 0, describeError(e), elapsed(start));
        }
    }

    /** 检查 path / body / form / multipart 里是否有还没就绪的占位符。 */
    private Optional<String> firstUnsetVariable(TestCaseDefinition testCase, Map<String, String> vars) {
        Optional<String> unset = TemplateVars.firstUnset(testCase.path(), vars);
        if (unset.isEmpty() && testCase.body() != null) {
            unset = TemplateVars.firstUnsetInObject(testCase.body(), vars);
        }
        if (unset.isEmpty()) {
            for (String value : testCase.formOrEmpty().values()) {
                unset = TemplateVars.firstUnset(value, vars);
                if (unset.isPresent()) {
                    break;
                }
            }
        }
        if (unset.isEmpty()) {
            for (var file : testCase.multipartOrEmpty().values()) {
                unset = TemplateVars.firstUnset(file.content(), vars);
                if (unset.isPresent()) {
                    break;
                }
            }
        }
        return unset;
    }

    /** 断言通过后把响应字段抽成运行期变量；节点缺失只记说明，不判 FAIL（依赖它的后续用例会 SKIP）。 */
    private void extractVariables(TestCaseDefinition testCase, JsonNode bodyNode,
                                  Map<String, String> vars, List<String> notes) {
        for (Map.Entry<String, String> entry : testCase.extractOrEmpty().entrySet()) {
            JsonNode node = JsonAssertions.resolve(bodyNode, entry.getValue());
            if (node == null || node.isMissingNode() || node.isNull()) {
                notes.add("未提取到 " + entry.getKey() + "（" + entry.getValue() + " 缺失）");
                continue;
            }
            if (node.isContainerNode()) {
                notes.add("未提取到 " + entry.getKey() + "（" + entry.getValue() + " 不是标量值）");
                continue;
            }
            vars.put(entry.getKey(), node.asText());
        }
    }

    /** 懒加载：首次需要时用环境变量里的教师凭据登录一次；token 原样透传，不解析、不自签。 */
    private String teacherToken() throws IOException, InterruptedException {
        if (teacherLoginAttempted) {
            return teacherToken;
        }
        teacherLoginAttempted = true;
        String username = properties.getTeacherUsername();
        String password = properties.getTeacherPassword();
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            teacherSkipReason = "未配置 NMR_TEACHER_USERNAME / NMR_TEACHER_PASSWORD";
            return null;
        }

        Map<String, Object> loginBody = new LinkedHashMap<>();
        loginBody.put("username", username);
        loginBody.put("password", password);
        HttpExecutor.HttpResult login = executor.send("POST", properties.getBaseUrl() + "/api/auth/login",
                Map.of(), json.writeValueAsString(loginBody));
        String token = parse(login.body()).path("token").asText(null);
        if (login.status() != 200 || token == null || token.isBlank()) {
            teacherSkipReason = "教师账号登录失败：HTTP " + login.status() + " | body=" + abbreviate(login.body());
            return null;
        }
        teacherToken = token;
        return teacherToken;
    }

    private String describeError(Exception e) {
        String message = e.getMessage() == null
                ? e.getClass().getSimpleName()
                : e.getClass().getSimpleName() + ": " + e.getMessage();
        if (e.getCause() != null && e.getCause().getMessage() != null) {
            message += " (" + e.getCause().getMessage() + ")";
        }
        return message;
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
        if (studentToken != null && !studentToken.isBlank()) {
            studentUsername = username;
            studentPassword = password;
        }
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
