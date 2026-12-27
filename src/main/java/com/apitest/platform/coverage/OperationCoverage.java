package com.apitest.platform.coverage;

import java.util.List;

/**
 * 契约里单个接口的用例覆盖情况。
 *
 * @param caseCount 命中该接口模板的用例数
 * @param caseNames 命中该接口模板的用例名（便于定位缺口）
 */
public record OperationCoverage(String method, String path, String tier, boolean mutating,
                                boolean covered, int caseCount, List<String> caseNames) {
}
