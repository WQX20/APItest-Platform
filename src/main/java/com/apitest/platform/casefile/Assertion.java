package com.apitest.platform.casefile;

/**
 * 单条确定性断言。三个字段可同时出现（按 AND 组合）：
 * expected = 值相等；exists = 节点存在性；contains = 文本包含。
 *
 * @param path     JSON 路径（点分，如 pagination.total、questions.length、user.username）
 * @param expected 期望值（字符串 / 数字 / 布尔）
 * @param exists   期望是否存在（非缺失且非 null）
 * @param contains 期望文本包含
 */
public record Assertion(String path, Object expected, Boolean exists, String contains) {
}
