package com.apitest.platform.runner;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 一次套件执行的报告。
 *
 * @param runStatus         OK（跑完一轮）/ ENV_UNAVAILABLE（前置探活失败，未执行任何用例）
 * @param environmentDetail 环境不可用时的原因；环境正常为 null
 */
public record RunReport(OffsetDateTime startedAt, String baseUrl, String runStatus,
                        String environmentDetail, List<CaseResult> results) {

    public static final String STATUS_OK = "OK";
    public static final String STATUS_ENV_UNAVAILABLE = "ENV_UNAVAILABLE";

    public boolean environmentAvailable() {
        return STATUS_OK.equals(runStatus);
    }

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
