package com.apitest.platform.coverage;

import com.apitest.platform.casefile.TestCaseDefinition;
import com.apitest.platform.openapi.ApiOperation;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 把用例的 method + path 匹配到 OpenAPI 的接口模板上，算覆盖缺口。
 * 匹配规则：去掉查询串后逐段比较；模板段 {topicId} 与用例里的 {{sessionId}} 都按通配段处理。
 */
public final class CoverageAnalyzer {

    private CoverageAnalyzer() {
    }

    public static CoverageReport analyze(List<ApiOperation> operations, List<TestCaseDefinition> cases, String tier) {
        List<OperationCoverage> entries = new ArrayList<>();
        Map<String, CoverageReport.TierSummary> summary = new LinkedHashMap<>();

        for (ApiOperation operation : operations) {
            List<String> names = cases.stream()
                    .filter(testCase -> matches(operation, testCase))
                    .map(TestCaseDefinition::name)
                    .toList();
            entries.add(new OperationCoverage(operation.method(), operation.path(), operation.tier(),
                    operation.mutating(), !names.isEmpty(), names.size(), names));

            CoverageReport.TierSummary current = summary.getOrDefault(operation.tier(),
                    new CoverageReport.TierSummary(0, 0));
            summary.put(operation.tier(), new CoverageReport.TierSummary(
                    current.total() + 1, current.covered() + (names.isEmpty() ? 0 : 1)));
        }

        String normalizedTier = tier == null || tier.isBlank() ? null : tier.trim();
        List<OperationCoverage> filtered = normalizedTier == null
                ? entries
                : entries.stream().filter(entry -> entry.tier().equalsIgnoreCase(normalizedTier)).toList();
        return new CoverageReport(OffsetDateTime.now(), normalizedTier, summary, filtered);
    }

    /** 用例是否命中该接口模板。 */
    static boolean matches(ApiOperation operation, TestCaseDefinition testCase) {
        if (testCase.method() == null || testCase.path() == null) {
            return false;
        }
        if (!operation.method().equalsIgnoreCase(testCase.method().trim())) {
            return false;
        }
        List<String> template = segments(operation.path());
        List<String> actual = segments(stripQuery(testCase.path()));
        if (template.size() != actual.size()) {
            return false;
        }
        for (int i = 0; i < template.size(); i++) {
            String expected = template.get(i);
            String candidate = actual.get(i);
            if (expected.startsWith("{") && expected.endsWith("}")) {
                if (candidate.isBlank()) {
                    return false;
                }
                continue;
            }
            if (candidate.startsWith("{{") && candidate.endsWith("}}")) {
                continue;
            }
            if (!expected.equals(candidate)) {
                return false;
            }
        }
        return true;
    }

    private static String stripQuery(String path) {
        int index = path.indexOf('?');
        return index < 0 ? path : path.substring(0, index);
    }

    private static List<String> segments(String path) {
        List<String> segments = new ArrayList<>();
        for (String segment : path.split("/")) {
            if (!segment.isBlank()) {
                segments.add(segment);
            }
        }
        return segments;
    }
}
