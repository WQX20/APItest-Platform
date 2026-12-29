package com.apitest.platform.mcp;

import com.apitest.platform.casefile.CaseLoader;
import com.apitest.platform.config.PlatformProperties;
import com.apitest.platform.coverage.CoverageReport;
import com.apitest.platform.draft.BoundaryDraftDeriver;
import com.apitest.platform.openapi.ApiOperation;
import com.apitest.platform.openapi.OpenApiLoader;
import com.apitest.platform.report.InMemoryReportStore;
import com.apitest.platform.report.RunService;
import com.apitest.platform.runner.CaseResult;
import com.apitest.platform.runner.HttpExecutor;
import com.apitest.platform.runner.RunReport;
import com.apitest.platform.runner.SuiteRunner;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** MCP stdio 协议单测：直接喂 JSON-RPC 行，验证 initialize / tools/list / tools/call。 */
class McpStdioServerTest {

    private final ObjectMapper json = new ObjectMapper();
    private final McpStdioServer server = new McpStdioServer(
            new StubRunner(),
            new RunService(new StubRunner(), new InMemoryReportStore(10)),
            new BoundaryDraftDeriver(new PlatformProperties()));

    @Test
    void initializeReportsProtocolAndToolsCapability() throws Exception {
        JsonNode response = json.readTree(server.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"initialize\",\"params\":{}}"));

        assertEquals("2024-11-05", response.path("result").path("protocolVersion").asText());
        assertTrue(response.path("result").path("capabilities").has("tools"));
        assertEquals("ai-api-test-platform", response.path("result").path("serverInfo").path("name").asText());
    }

    @Test
    void notificationsGetNoResponseAndUnknownMethodsReturnJsonRpcError() throws Exception {
        assertNull(server.handleLine("{\"jsonrpc\":\"2.0\",\"method\":\"notifications/initialized\"}"));

        JsonNode error = json.readTree(server.handleLine("{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"nope\"}"));
        assertEquals(-32601, error.path("error").path("code").asInt());

        JsonNode parseError = json.readTree(server.handleLine("not json"));
        assertEquals(-32700, parseError.path("error").path("code").asInt());
    }

    @Test
    void toolsListExposesSixDeterministicTools() throws Exception {
        JsonNode response = json.readTree(server.handleLine(
                "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}"));
        JsonNode tools = response.path("result").path("tools");

        assertEquals(6, tools.size());
        List<String> names = new ArrayList<>();
        tools.forEach(tool -> names.add(tool.path("name").asText()));
        assertTrue(names.containsAll(List.of("list_operations", "get_coverage", "run_suite",
                "list_runs", "get_run", "derive_boundary_drafts")));
    }

    @Test
    void toolCallsReturnTextContentWithJsonPayload() throws Exception {
        JsonNode operations = callTool("list_operations", "{\"tier\":\"P0\"}");
        assertFalse(operations.path("result").path("isError").asBoolean());
        String operationsText = operations.path("result").path("content").get(0).path("text").asText();
        assertTrue(operationsText.contains("/health"));

        JsonNode coverage = callTool("get_coverage", "{}");
        assertTrue(coverage.path("result").path("content").get(0).path("text").asText().contains("summary"));

        JsonNode run = callTool("run_suite", "{\"suite\":\"p0\"}");
        JsonNode runPayload = json.readTree(run.path("result").path("content").get(0).path("text").asText());
        assertTrue(runPayload.path("runId").asText().length() > 0);
        assertEquals("p0", runPayload.path("suite").asText());
        assertEquals(2, runPayload.path("total").asInt());

        JsonNode runs = callTool("list_runs", "{\"limit\":5}");
        String runsText = runs.path("result").path("content").get(0).path("text").asText();
        assertTrue(runsText.contains("\"suite\":\"p0\""));

        JsonNode drafts = callTool("derive_boundary_drafts", "{\"tier\":\"P0\"}");
        assertTrue(drafts.path("result").path("content").get(0).path("text").asText().contains("pending"));
    }

    @Test
    void unknownToolAndMissingRunAreReportedAsToolErrors() throws Exception {
        JsonNode unknown = callTool("no_such_tool", "{}");
        assertTrue(unknown.path("result").path("isError").asBoolean());

        JsonNode missingRun = callTool("get_run", "{\"runId\":\"nope\"}");
        assertTrue(missingRun.path("result").path("isError").asBoolean());
        assertTrue(missingRun.path("result").path("content").get(0).path("text").asText().contains("找不到执行记录"));
    }

    @Test
    void toolCallsAreAppendedToAuditLog(@TempDir Path dir) throws Exception {
        Path auditLog = dir.resolve("mcp-calls.log");
        McpStdioServer audited = new McpStdioServer(new StubRunner(),
                new RunService(new StubRunner(), new InMemoryReportStore(10)),
                new BoundaryDraftDeriver(new PlatformProperties()), auditLog);

        audited.handleLine("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/call\","
                + "\"params\":{\"name\":\"list_operations\",\"arguments\":{\"tier\":\"P0\"}}}");

        String text = Files.readString(auditLog);
        assertTrue(text.contains("tools/call"));
        assertTrue(text.contains("list_operations"));
        assertTrue(text.contains("\"tier\":\"P0\""));
        assertTrue(text.contains("isError=false"));
    }

    private JsonNode callTool(String name, String argumentsJson) throws Exception {
        String request = "{\"jsonrpc\":\"2.0\",\"id\":3,\"method\":\"tools/call\",\"params\":{\"name\":\""
                + name + "\",\"arguments\":" + argumentsJson + "}}";
        JsonNode response = json.readTree(server.handleLine(request));
        assertNotNull(response.path("result"));
        return response;
    }

    /** 测试替身：不联网，固定返回一条通过 + 一条 SKIP 的报告。 */
    private static class StubRunner extends SuiteRunner {

        StubRunner() {
            super(new PlatformProperties(), new OpenApiLoader(), new CaseLoader(),
                    new HttpExecutor(1, 1, 1000));
        }

        @Override
        public List<ApiOperation> operations() {
            return List.of(new ApiOperation("GET", "/health", "探活", "P0", false));
        }

        @Override
        public CoverageReport coverage(String tier) {
            return new CoverageReport(OffsetDateTime.parse("2026-01-01T00:00:00Z"), tier,
                    Map.of("P0", new CoverageReport.TierSummary(1, 1)), List.of());
        }

        @Override
        public RunReport runSuite(String suite) {
            return new RunReport(OffsetDateTime.parse("2026-01-01T00:00:00Z"), "http://localhost:3101",
                    RunReport.STATUS_OK, null,
                    List.of(new CaseResult("HEALTH-01", "PASS", 200, "ok", 3),
                            new CaseResult("TCH-04", "SKIP", 0, "变量未就绪", 1)));
        }
    }
}
