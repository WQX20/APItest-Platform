package com.apitest.platform.casefile;

import java.util.List;
import java.util.Map;

/**
 * 一条待执行的接口用例（来自用例 YAML）。
 *
 * @param name         用例名称
 * @param method       HTTP 方法
 * @param path         路径（可带查询串），支持 {{unique}} 占位符
 * @param auth         none（默认）/ student
 * @param body         请求体（自动序列化为 JSON），支持 {{unique}} 占位符
 * @param expectStatus 期望状态码
 * @param assertions   断言列表
 */
public record TestCaseDefinition(
        String name,
        String method,
        String path,
        String auth,
        Map<String, Object> body,
        Integer expectStatus,
        List<Assertion> assertions) {

    public String authOrDefault() {
        return auth == null || auth.isBlank() ? "none" : auth;
    }
}
