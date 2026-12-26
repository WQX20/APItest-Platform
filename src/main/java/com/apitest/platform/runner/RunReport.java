package com.apitest.platform.runner;

import java.time.OffsetDateTime;
import java.util.List;

/** 一次套件执行的报告。 */
public record RunReport(OffsetDateTime startedAt, String baseUrl, List<CaseResult> results) {

    public long passed() {
        return results.stream().filter(result -> "PASS".equals(result.status())).count();
    }

    public long failed() {
        return results.stream().filter(result -> "FAIL".equals(result.status())).count();
    }

    public long skipped() {
        return results.stream().filter(result -> "SKIP".equals(result.status())).count();
    }
}
