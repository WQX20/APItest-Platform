package com.apitest.platform.web;

import com.apitest.platform.casefile.CaseLoader;
import com.apitest.platform.config.PlatformProperties;
import com.apitest.platform.coverage.CoverageReport;
import com.apitest.platform.coverage.OperationCoverage;
import com.apitest.platform.draft.BoundaryDraftDeriver;
import com.apitest.platform.openapi.ApiOperation;
import com.apitest.platform.openapi.OpenApiLoader;
import com.apitest.platform.report.InMemoryReportStore;
import com.apitest.platform.report.RunService;
import com.apitest.platform.runner.CaseResult;
import com.apitest.platform.runner.HttpExecutor;
import com.apitest.platform.runner.RunReport;
import com.apitest.platform.runner.SuiteRunner;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 控制器单测：用测试替身替换 SuiteRunner，不起 Spring 容器、不联网。 */
class PlatformControllerTest {

    private final StubSuiteRunner stubRunner = new StubSuiteRunner();
    private final MockMvc mockMvc = MockMvcBuilders
            .standaloneSetup(new PlatformController(stubRunner,
                    new RunService(stubRunner, new InMemoryReportStore(10)),
                    new BoundaryDraftDeriver(new PlatformProperties())))
            .build();

    @Test
    void operationsCanBeFilteredByTier() throws Exception {
        mockMvc.perform(get("/api/operations").param("tier", "P0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].path").value("/health"))
                .andExpect(jsonPath("$[0].tier").value("P0"))
                .andExpect(jsonPath("$[1]").doesNotExist());
    }

    @Test
    void coverageEndpointEchoesTierAndSummary() throws Exception {
        mockMvc.perform(get("/api/coverage").param("tier", "P0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value("P0"))
                .andExpect(jsonPath("$.summary.P0.total").value(1))
                .andExpect(jsonPath("$.summary.P0.covered").value(1))
                .andExpect(jsonPath("$.operations[0].path").value("/health"))
                .andExpect(jsonPath("$.operations[0].covered").value(true))
                .andExpect(jsonPath("$.operations[0].caseNames[0]").value("HEALTH-01"));
    }

    @Test
    void runEndpointReportsRunStatusAndEnvironmentDetail() throws Exception {
        mockMvc.perform(post("/api/runs/p0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.suite").value("p0"))
                .andExpect(jsonPath("$.id").exists())
                .andExpect(jsonPath("$.report.runStatus").value(RunReport.STATUS_ENV_UNAVAILABLE))
                .andExpect(jsonPath("$.report.environmentDetail").value("环境探活失败：/health 返回 status=DOWN"))
                .andExpect(jsonPath("$.report.results[0].name").value("环境探活"));
    }

    @Test
    void runsListAndLookupUseStoredRuns() throws Exception {
        String body = mockMvc.perform(post("/api/runs/p0"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String runId = new ObjectMapper().readTree(body).path("id").asText();

        mockMvc.perform(get("/api/runs").param("limit", "5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].suite").value("p0"))
                .andExpect(jsonPath("$[0].failed").value(1));

        mockMvc.perform(get("/api/runs/" + runId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.report.results[0].name").value("环境探活"));

        mockMvc.perform(get("/api/runs/not-exist-id"))
                .andExpect(status().isNotFound());
    }

    @Test
    void boundaryDraftsEndpointReturnsReviewablePendingDrafts() throws Exception {
        mockMvc.perform(get("/api/drafts/boundary").param("tier", "P0"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tier").value("P0"))
                .andExpect(jsonPath("$.includeMutating").value(false))
                .andExpect(jsonPath("$.drafts[0].reviewStatus").value("pending"))
                .andExpect(jsonPath("$.drafts[0].expectStatus").value(400));
    }

    private static class StubSuiteRunner extends SuiteRunner {

        StubSuiteRunner() {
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
                    Map.of("P0", new CoverageReport.TierSummary(1, 1)),
                    List.of(new OperationCoverage("GET", "/health", "P0", false, true, 1,
                            List.of("HEALTH-01"))));
        }

        @Override
        public RunReport runSuite(String suite) {
            return new RunReport(OffsetDateTime.parse("2026-01-01T00:00:00Z"), "http://localhost:3101",
                    RunReport.STATUS_ENV_UNAVAILABLE, "环境探活失败：/health 返回 status=DOWN",
                    List.of(new CaseResult("环境探活", "FAIL", 0, "环境探活失败：/health 返回 status=DOWN", 0)));
        }
    }
}
