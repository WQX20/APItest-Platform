package com.apitest.platform.coverage;

import com.apitest.platform.casefile.TestCaseDefinition;
import com.apitest.platform.openapi.ApiOperation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 覆盖率匹配单测：模板通配段、查询串剥离、tier 汇总。 */
class CoverageAnalyzerTest {

    private static final List<ApiOperation> OPERATIONS = List.of(
            new ApiOperation("GET", "/health", "探活", "P0", false),
            new ApiOperation("GET", "/api/quizzes/database/topic/{topicId}/questions", "分页取题", "P0", false),
            new ApiOperation("GET", "/api/quizzes/session/{id}", "会话题目", "P0", false),
            new ApiOperation("POST", "/api/quizzes/session/{id}/submit", "提交会话", "P0", false),
            new ApiOperation("PATCH", "/api/teacher/assignments/{id}", "改作业状态", "P1", true));

    private static final List<TestCaseDefinition> CASES = List.of(
            testCase("HEALTH-01", "GET", "/health"),
            testCase("QUIZ-01", "GET", "/api/quizzes/database/topic/pulse-water-suppression/questions?page=1&limit=5"),
            testCase("SESSION-02", "GET", "/api/quizzes/session/{{sessionId}}"),
            testCase("SESSION-03", "POST", "/api/quizzes/session/{{sessionId}}/submit"),
            testCase("WRONG-METHOD", "POST", "/health"));

    private static TestCaseDefinition testCase(String name, String method, String path) {
        return new TestCaseDefinition(name, method, path, null, null, null, null, null, null, null, null);
    }

    @Test
    void matchesTemplatesIncludingPathParametersAndQueryStrings() {
        assertTrue(CoverageAnalyzer.matches(OPERATIONS.get(1), CASES.get(1)));
        assertTrue(CoverageAnalyzer.matches(OPERATIONS.get(2), CASES.get(2)));
        assertTrue(CoverageAnalyzer.matches(OPERATIONS.get(3), CASES.get(3)));
        assertFalse(CoverageAnalyzer.matches(OPERATIONS.get(0), CASES.get(4)));
        assertFalse(CoverageAnalyzer.matches(OPERATIONS.get(4), CASES.get(0)));
    }

    @Test
    void summarizesByTierAndFiltersOperations() {
        CoverageReport report = CoverageAnalyzer.analyze(OPERATIONS, CASES, null);

        assertEquals(new CoverageReport.TierSummary(4, 4), report.summary().get("P0"));
        assertEquals(new CoverageReport.TierSummary(1, 0), report.summary().get("P1"));
        assertEquals(5, report.operations().size());

        OperationCoverage quiz = report.operations().stream()
                .filter(entry -> entry.path().endsWith("/questions"))
                .findFirst().orElseThrow();
        assertTrue(quiz.covered());
        assertEquals(List.of("QUIZ-01"), quiz.caseNames());

        CoverageReport p1Only = CoverageAnalyzer.analyze(OPERATIONS, CASES, "P1");
        assertEquals(1, p1Only.operations().size());
        assertEquals("PATCH", p1Only.operations().get(0).method());
        assertFalse(p1Only.operations().get(0).covered());
        assertEquals(2, p1Only.summary().size());
    }
}
