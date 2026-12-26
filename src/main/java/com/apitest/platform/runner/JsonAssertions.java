package com.apitest.platform.runner;

import com.apitest.platform.casefile.Assertion;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.MissingNode;

import java.util.Optional;

/** 确定性断言：只看响应 JSON 的结构与字段值，不做任何模型判断。 */
public final class JsonAssertions {

    private JsonAssertions() {
    }

    /** 解析点分路径，支持数组下标与 .length（例：questions.length、items[0].id）；找不到返回 MissingNode。 */
    public static JsonNode resolve(JsonNode root, String path) {
        if (root == null || path == null || path.isBlank()) {
            return MissingNode.getInstance();
        }
        JsonNode current = root;
        String[] segments = path.split("\\.");
        for (int i = 0; i < segments.length; i++) {
            if (current == null || current.isMissingNode()) {
                return MissingNode.getInstance();
            }
            String segment = segments[i];
            String name = segment;
            Integer index = null;
            int bracket = segment.indexOf('[');
            if (bracket >= 0) {
                int close = segment.indexOf(']');
                if (close < bracket) {
                    return MissingNode.getInstance();
                }
                name = segment.substring(0, bracket);
                index = Integer.parseInt(segment.substring(bracket + 1, close));
            }
            if ("length".equals(name) && current.isArray()) {
                if (i != segments.length - 1 || index != null) {
                    return MissingNode.getInstance();
                }
                return IntNode.valueOf(current.size());
            }
            if (!name.isEmpty()) {
                if (!current.has(name)) {
                    return MissingNode.getInstance();
                }
                current = current.get(name);
            }
            if (index != null) {
                if (!current.isArray() || index < 0 || index >= current.size()) {
                    return MissingNode.getInstance();
                }
                current = current.get(index);
            }
        }
        return current;
    }

    /** 校验一条断言；返回失败描述，全部满足返回空。 */
    public static Optional<String> check(JsonNode root, Assertion assertion) {
        if (assertion == null || assertion.path() == null) {
            return Optional.empty();
        }
        JsonNode actual = resolve(root, assertion.path());
        if (assertion.exists() != null) {
            boolean present = !(actual.isMissingNode() || actual.isNull());
            if (present != assertion.exists()) {
                return Optional.of(assertion.path() + " 存在性期望 " + assertion.exists() + "，实际 " + describe(actual));
            }
        }
        if (assertion.expected() != null && !valueMatches(actual, assertion.expected())) {
            return Optional.of(assertion.path() + " 期望 " + assertion.expected() + "，实际 " + describe(actual));
        }
        if (assertion.contains() != null
                && (!actual.isTextual() || !actual.asText().contains(assertion.contains()))) {
            return Optional.of(assertion.path() + " 期望包含 " + assertion.contains() + "，实际 " + describe(actual));
        }
        return Optional.empty();
    }

    static boolean valueMatches(JsonNode actual, Object expected) {
        if (actual == null || actual.isMissingNode()) {
            return false;
        }
        if (expected instanceof Number number) {
            return actual.isNumber() && Double.compare(actual.asDouble(), number.doubleValue()) == 0;
        }
        if (expected instanceof Boolean flag) {
            return actual.isBoolean() && actual.asBoolean() == flag;
        }
        if (expected instanceof String text) {
            return (actual.isTextual() || actual.isNumber() || actual.isBoolean())
                    && actual.asText().equals(text);
        }
        return false;
    }

    static String describe(JsonNode node) {
        if (node == null || node.isMissingNode()) {
            return "<缺失>";
        }
        if (node.isNull()) {
            return "null";
        }
        String text = node.toString();
        return text.length() > 120 ? text.substring(0, 120) + "..." : text;
    }
}
