package com.apitest.platform.runner;

/**
 * 单条用例执行结果。status 取值：PASS / FAIL / SKIP。
 */
public record CaseResult(String name, String status, int httpStatus, String detail, long durationMs) {
}
