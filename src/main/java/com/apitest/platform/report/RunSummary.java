package com.apitest.platform.report;

import java.time.OffsetDateTime;

/**
 * 执行记录摘要（列表查询用）。
 */
public record RunSummary(String id, String suite, String runStatus, OffsetDateTime startedAt, String baseUrl,
                         int total, long passed, long failed, long skipped) {
}
