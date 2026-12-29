package com.apitest.platform.mcp;

import com.apitest.platform.coverage.CoverageReport;
import com.apitest.platform.draft.BoundaryDraftDeriver;
import com.apitest.platform.openapi.ApiOperation;
import com.apitest.platform.report.RunService;
import com.apitest.platform.report.RunSummary;
import com.apitest.platform.report.StoredRun;
import com.apitest.platform.runner.CaseResult;
import com.apitest.platform.runner.SuiteRunner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 最小 MCP stdio 服务端：一行一条 JSON-RPC 2.0 消息，支持 initialize / tools/list / tools/call。
 * 只暴露确定性工具（查接口 / 覆盖率 / 跑套件 / 查执行 / 派生草稿），不做任何模型调用。
 */
public class McpStdioServer {

    private static final String PROTOCOL_VERSION = "2024-11-05";
    private static final String SERVER_NAME = "ai-api-test-platform";
    private static final String SERVER_VERSION = "0.1.0";

    private final SuiteRunner suiteRunner;
    private final RunService runService;
    private final BoundaryDraftDeriver draftDeriver;
    /** 审计日志文件；null 表示不写（单测默认如此）。每次请求追加一行，写失败不影响协议。 */
    private final Path auditLog;
    /** 时间输出成 ISO-8601 字符串（和 REST 一致），不写成 epoch 秒数。 */
    private final ObjectMapper json = JsonMapper.builder()
            .addModule(new JavaTimeModule())
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build();

    public McpStdioServer(SuiteRunner suiteRunner, RunService runService, BoundaryDraftDeriver draftDeriver) {
        this(suiteRunner, runService, draftDeriver, null);
    }

    public McpStdioServer(SuiteRunner suiteRunner, RunService runService, BoundaryDraftDeriver draftDeriver,
                          Path auditLog) {
        this.suiteRunner = suiteRunner;
        this.runService = runService;
        this.draftDeriver = draftDeriver;
        this.auditLog = auditLog;
    }

    /** 阻塞读 stdin、写 stdout，直到 EOF。日志必须走 stderr，否则会污染协议流。 */
    public void run() throws IOException {
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        PrintWriter out = new PrintWriter(new BufferedWriter(
                new OutputStreamWriter(System.out, StandardCharsets.UTF_8)), true);
        String line;
        while ((line = in.readLine()) != null) {
            if (line.isBlank()) {
                continue;
            }
            String response = handleLine(line);
            if (response != null) {
                out.println(response);
                out.flush();
            }
        }
    }

    /** 处理一行 JSON-RPC 请求；通知（无 id）返回 null。 */
    public String handleLine(String line) {
        long started = System.currentTimeMillis();
        JsonNode request;
        try {
            request = json.readTree(line);
        } catch (Exception e) {
            audit("parse-error", "", started, true);
            return error(null, -32700, "Parse error: " + e.getMessage());
        }
        JsonNode idNode = request.get("id");
        // JSON-RPC 2.0 要求响应 id 与请求 id 完全一致（同类型），所以保留原始 JsonNode 直接回写，不能转成 String。
        JsonNode id = idNode == null || idNode.isNull() ? null : idNode;
        String method = request.path("method").asText("");
        try {
            switch (method) {
                case "initialize":
                    audit(method, "", started, false);
                    return result(id, initializeResult());
                case "notifications/initialized":
                    audit(method, "", started, false);
                    return null;
                case "ping":
                    audit(method, "", started, false);
                    return result(id, json.createObjectNode());
                case "tools/list":
                    audit(method, "", started, false);
                    return result(id, toolsList());
                case "tools/call": {
                    JsonNode params = request.path("params");
                    ObjectNode toolResult = callTool(params);
                    audit(method, params.path("name").asText("") + " " + abbreviate(params.path("arguments")),
                            started, toolResult.path("isError").asBoolean(false));
                    return result(id, toolResult);
                }
                default:
                    audit(method, "", started, true);
                    return error(id, -32601, "Method not found: " + method);
            }
        } catch (Exception e) {
            audit(method, "", started, true);
            return error(id, -32603, e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    /** 追加一行审计记录（时间 | 方法 | 工具与参数 | 耗时 | isError）；写失败吞掉，不影响协议输出。 */
    private void audit(String method, String detail, long started, boolean isError) {
        if (auditLog == null) {
            return;
        }
        String record = OffsetDateTime.now() + " | " + method + " | " + detail
                + " | " + (System.currentTimeMillis() - started) + "ms | isError=" + isError;
        try {
            Path parent = auditLog.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Files.writeString(auditLog, record + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception ignored) {
            // 审计写入失败不影响协议
        }
    }

    private static String abbreviate(JsonNode node) {
        String text = node == null || node.isMissingNode() ? "" : node.toString();
        return text.length() <= 300 ? text : text.substring(0, 300) + "...";
    }

    private ObjectNode initializeResult() {
        ObjectNode result = json.createObjectNode();
        result.put("protocolVersion", PROTOCOL_VERSION);
        result.set("capabilities", json.createObjectNode().set("tools", json.createObjectNode()));
        ObjectNode serverInfo = result.putObject("serverInfo");
        serverInfo.put("name", SERVER_NAME);
        serverInfo.put("version", SERVER_VERSION);
        return result;
    }

    private ObjectNode toolsList() {
        ArrayNode tools = json.createArrayNode();

        ObjectNode listOpsProps = json.createObjectNode();
        listOpsProps.set("tier", param("string", "P0 / P1 / P2，可省略"));
        tools.add(tool("list_operations", "列出契约里的接口（可按 tier 过滤）",
                inputSchema(listOpsProps, List.of())));

        ObjectNode coverageProps = json.createObjectNode();
        coverageProps.set("tier", param("string", "按 tier 过滤明细，可省略"));
        tools.add(tool("get_coverage", "用例对契约接口的覆盖情况与缺口",
                inputSchema(coverageProps, List.of())));

        ObjectNode runProps = json.createObjectNode();
        runProps.set("suite", param("string", "套件名，默认 p0；可选 p1（会写测试库）"));
        tools.add(tool("run_suite", "跑一轮套件并落库，返回 runId、统计与未通过用例",
                inputSchema(runProps, List.of())));

        ObjectNode listRunsProps = json.createObjectNode();
        listRunsProps.set("limit", param("integer", "返回条数，默认 20"));
        tools.add(tool("list_runs", "历史执行列表（按时间倒序）",
                inputSchema(listRunsProps, List.of())));

        ObjectNode getRunProps = json.createObjectNode();
        getRunProps.set("runId", param("string", "执行 ID（run_suite / list_runs 返回）"));
        tools.add(tool("get_run", "按 runId 查一次执行的完整报告",
                inputSchema(getRunProps, List.of("runId"))));

        ObjectNode draftProps = json.createObjectNode();
        draftProps.set("tier", param("string", "P0 / P1 / P2，可省略"));
        draftProps.set("includeMutating", param("boolean", "是否包含写接口，默认 false"));
        tools.add(tool("derive_boundary_drafts", "从 OpenAPI 约束派生边界用例草稿（待人工审核）",
                inputSchema(draftProps, List.of())));

        ObjectNode result = json.createObjectNode();
        result.set("tools", tools);
        return result;
    }

    private ObjectNode callTool(JsonNode params) {
        String name = params.path("name").asText("");
        JsonNode args = params.path("arguments");
        try {
            return switch (name) {
                case "list_operations" -> toolResult(callListOperations(args));
                case "get_coverage" -> toolResult(callCoverage(args));
                case "run_suite" -> toolResult(callRunSuite(args));
                case "list_runs" -> toolResult(callListRuns(args));
                case "get_run" -> toolResult(callGetRun(args));
                case "derive_boundary_drafts" -> toolResult(callDeriveDrafts(args));
                default -> toolError("未知工具: " + name);
            };
        } catch (Exception e) {
            return toolError(e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    private String callListOperations(JsonNode args) throws IOException {
        String tier = textOrNull(args, "tier");
        List<ApiOperation> operations = suiteRunner.operations();
        List<ApiOperation> filtered = tier == null
                ? operations
                : operations.stream().filter(operation -> operation.tier().equalsIgnoreCase(tier)).toList();
        return json.writeValueAsString(filtered);
    }

    private String callCoverage(JsonNode args) throws IOException {
        CoverageReport report = suiteRunner.coverage(textOrNull(args, "tier"));
        return json.writeValueAsString(report);
    }

    private String callRunSuite(JsonNode args) throws IOException {
        String suite = textOrNull(args, "suite");
        StoredRun run = runService.runSuite(suite == null ? "p0" : suite);
        ObjectNode summary = json.createObjectNode();
        summary.put("runId", run.id());
        summary.put("suite", run.suite());
        summary.put("runStatus", run.report().runStatus());
        summary.put("total", run.report().results().size());
        summary.put("passed", run.report().passed());
        summary.put("failed", run.report().failed());
        summary.put("skipped", run.report().skipped());
        ArrayNode notPassed = summary.putArray("notPassed");
        for (CaseResult result : run.report().results()) {
            if (!"PASS".equals(result.status())) {
                ObjectNode item = notPassed.addObject();
                item.put("name", result.name());
                item.put("status", result.status());
                item.put("httpStatus", result.httpStatus());
                item.put("detail", result.detail());
            }
        }
        return json.writeValueAsString(summary);
    }

    private String callListRuns(JsonNode args) throws IOException {
        int limit = args.path("limit").asInt(20);
        return json.writeValueAsString(runService.list(limit));
    }

    private String callGetRun(JsonNode args) throws IOException {
        String runId = textOrNull(args, "runId");
        if (runId == null) {
            throw new IllegalArgumentException("缺少参数 runId");
        }
        Optional<StoredRun> run = runService.find(runId);
        if (run.isEmpty()) {
            throw new IllegalArgumentException("找不到执行记录: " + runId);
        }
        return json.writeValueAsString(run.get());
    }

    private String callDeriveDrafts(JsonNode args) throws IOException {
        String tier = textOrNull(args, "tier");
        boolean includeMutating = args.path("includeMutating").asBoolean(false);
        return json.writeValueAsString(draftDeriver.derive(tier, includeMutating));
    }

    private ObjectNode toolResult(String text) {
        ObjectNode result = json.createObjectNode();
        ArrayNode content = result.putArray("content");
        ObjectNode item = content.addObject();
        item.put("type", "text");
        item.put("text", text);
        result.put("isError", false);
        return result;
    }

    private ObjectNode toolError(String message) {
        ObjectNode result = json.createObjectNode();
        ArrayNode content = result.putArray("content");
        ObjectNode item = content.addObject();
        item.put("type", "text");
        item.put("text", message);
        result.put("isError", true);
        return result;
    }

    private String result(JsonNode id, ObjectNode result) {
        ObjectNode response = json.createObjectNode();
        response.put("jsonrpc", "2.0");
        if (id != null) {
            response.set("id", id);
        } else {
            response.putNull("id");
        }
        response.set("result", result);
        return response.toString();
    }

    private String error(JsonNode id, int code, String message) {
        ObjectNode response = json.createObjectNode();
        response.put("jsonrpc", "2.0");
        if (id != null) {
            response.set("id", id);
        } else {
            response.putNull("id");
        }
        ObjectNode error = response.putObject("error");
        error.put("code", code);
        error.put("message", message);
        return response.toString();
    }

    private static String textOrNull(JsonNode args, String field) {
        JsonNode node = args.path(field);
        if (node.isMissingNode() || node.isNull()) {
            return null;
        }
        String text = node.asText("");
        return text.isBlank() ? null : text.trim();
    }

    private ObjectNode inputSchema(ObjectNode properties, List<String> required) {
        ObjectNode schema = json.createObjectNode();
        schema.put("type", "object");
        schema.set("properties", properties);
        if (!required.isEmpty()) {
            ArrayNode requiredNode = schema.putArray("required");
            required.forEach(requiredNode::add);
        }
        return schema;
    }

    private ObjectNode param(String type, String description) {
        ObjectNode node = json.createObjectNode();
        node.put("type", type);
        node.put("description", description);
        return node;
    }

    private ObjectNode tool(String name, String description, ObjectNode inputSchema) {
        ObjectNode node = json.createObjectNode();
        node.put("name", name);
        node.put("description", description);
        node.set("inputSchema", inputSchema);
        return node;
    }
}
