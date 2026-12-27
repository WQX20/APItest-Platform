package com.apitest.platform.runner;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 占位符渲染单测：不依赖网络，验证 {{unique}} / {{var}} 与未就绪变量识别。 */
class TemplateVarsTest {

    @Test
    void uniqueIsAlwaysReadyAndRendered() {
        Map<String, String> vars = Map.of();

        assertTrue(TemplateVars.firstUnset("POST /api/auth/register p0_case_{{unique}}", vars).isEmpty());
        assertEquals("/api/auth/register", TemplateVars.render("/api/auth/register", "abc123", vars));
        assertEquals("p0_case_abc123", TemplateVars.render("p0_case_{{unique}}", "abc123", vars));
    }

    @Test
    void missingVariableIsReportedUntilExtracted() {
        Map<String, String> vars = Map.of();

        assertEquals(Optional.of("sessionId"),
                TemplateVars.firstUnset("/api/quizzes/session/{{sessionId}}", vars));
        assertEquals(Optional.of("sessionId"),
                TemplateVars.firstUnset("/api/quizzes/session/{{ sessionId }}", vars));

        Map<String, String> filled = new LinkedHashMap<>();
        filled.put("sessionId", "sid-123");
        assertTrue(TemplateVars.firstUnset("/api/quizzes/session/{{sessionId}}", filled).isEmpty());
        assertEquals("/api/quizzes/session/sid-123",
                TemplateVars.render("/api/quizzes/session/{{sessionId}}", "abc123", filled));
    }

    @Test
    void nestedObjectsAndListsAreScannedAndRendered() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("username", "p0_case_{{unique}}");
        body.put("answers", Map.of("q1", "{{answer}}"));
        body.put("tags", List.of("{{unique}}", 7));

        assertEquals(Optional.of("answer"), TemplateVars.firstUnsetInObject(body, Map.of()));

        Map<String, String> vars = Map.of("answer", "a");
        assertTrue(TemplateVars.firstUnsetInObject(body, vars).isEmpty());

        @SuppressWarnings("unchecked")
        Map<String, Object> rendered = (Map<String, Object>) TemplateVars.renderObject(body, "abc123", vars);
        assertEquals("p0_case_abc123", rendered.get("username"));
        assertEquals(Map.of("q1", "a"), rendered.get("answers"));
        assertEquals(List.of("abc123", 7), rendered.get("tags"));
    }
}
