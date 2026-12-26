package com.apitest.platform.openapi;

/**
 * OpenAPI 契约里解析出的单个接口操作。
 *
 * @param method   HTTP 方法（大写）
 * @param path     路径模板，如 /api/quizzes/session/{id}
 * @param summary  摘要
 * @param tier     自定义扩展 x-test-tier（P0 / P1 / P2 / unclassified）
 * @param mutating 自定义扩展 x-test-mutating（会写数据库或文件）
 */
public record ApiOperation(String method, String path, String summary, String tier, boolean mutating) {
}
