package com.apitest.platform.runner;

import com.apitest.platform.casefile.Assertion;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 断言引擎单测：不依赖网络，验证路径解析与类型化比较。 */
class JsonAssertionsTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void resolvesNestedPathArrayIndexAndLength() throws Exception {
        JsonNode root = json.readTree(
                "{\"pagination\":{\"total\":31},\"questions\":[{\"id\":\"q1\"},{\"id\":\"q2\"}],\"user\":{\"username\":\"u1\"}}");

        assertEquals(31, JsonAssertions.resolve(root, "pagination.total").asInt());
        assertEquals(2, JsonAssertions.resolve(root, "questions.length").asInt());
        assertEquals("q2", JsonAssertions.resolve(root, "questions[1].id").asText());
        assertEquals("u1", JsonAssertions.resolve(root, "user.username").asText());
        assertTrue(JsonAssertions.resolve(root, "user.missing").isMissingNode());
        assertTrue(JsonAssertions.resolve(root, "questions[5]").isMissingNode());
    }

    @Test
    void numberStringAndBooleanExpectationsAreTyped() throws Exception {
        JsonNode root = json.readTree("{\"total\":31,\"status\":\"OK\",\"ok\":true}");

        assertTrue(JsonAssertions.check(root, new Assertion("total", 31, null, null)).isEmpty());
        assertTrue(JsonAssertions.check(root, new Assertion("total", "31", null, null)).isEmpty());
        assertTrue(JsonAssertions.check(root, new Assertion("total", 32, null, null)).isPresent());

        assertTrue(JsonAssertions.check(root, new Assertion("ok", true, null, null)).isEmpty());
        assertTrue(JsonAssertions.check(root, new Assertion("ok", false, null, null)).isPresent());

        assertTrue(JsonAssertions.check(root, new Assertion("status", "OK", null, null)).isEmpty());
        assertTrue(JsonAssertions.check(root, new Assertion("status", "NO", null, null)).isPresent());
    }

    @Test
    void existsAndContainsAssertions() throws Exception {
        JsonNode root = json.readTree(
                "{\"error\":\"AI模型尚未配置，请在服务端设置 SILICONFLOW_API_KEY\"}");

        assertTrue(JsonAssertions.check(root, new Assertion("error", null, true, null)).isEmpty());
        assertTrue(JsonAssertions.check(root, new Assertion("missing", null, true, null)).isPresent());
        assertTrue(JsonAssertions.check(root, new Assertion("error", null, null, "尚未配置")).isEmpty());
        assertTrue(JsonAssertions.check(root, new Assertion("error", null, null, "不存在")).isPresent());
    }
}
