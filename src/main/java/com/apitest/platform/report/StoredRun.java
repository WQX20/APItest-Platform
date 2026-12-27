package com.apitest.platform.report;

import com.apitest.platform.runner.RunReport;

/**
 * 已落库/已缓存的一次执行：runId + 套件名 + 报告。
 */
public record StoredRun(String id, String suite, RunReport report) {
}
