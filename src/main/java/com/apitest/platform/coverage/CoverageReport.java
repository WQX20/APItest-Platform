package com.apitest.platform.coverage;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

/**
 * 覆盖率报告。summary 按 tier 汇总全部接口（不受 tier 过滤影响），operations 是按 tier 过滤后的明细。
 *
 * @param tier 本次查询的 tier；null 表示全部
 */
public record CoverageReport(OffsetDateTime generatedAt, String tier,
                             Map<String, TierSummary> summary, List<OperationCoverage> operations) {

    /** 某个 tier（含 unclassified）的接口总数与已覆盖数。 */
    public record TierSummary(int total, int covered) {
    }
}
