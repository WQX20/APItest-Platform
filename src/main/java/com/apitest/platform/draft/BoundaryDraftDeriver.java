package com.apitest.platform.draft;

import com.apitest.platform.config.PlatformProperties;
import com.apitest.platform.support.Locations;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.fasterxml.jackson.dataformat.yaml.YAMLGenerator;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 从 OpenAPI 的参数/请求体约束派生边界用例草稿。
 * 只做确定性推导（enum / minimum / maximum / minLength / maxLength / required），
 * 草稿统一标 reviewStatus=pending，必须人工确认后才能移入 cases/ 成为可执行用例。
 */
public class BoundaryDraftDeriver {

    private static final List<String> METHODS = List.of("get", "post", "put", "patch", "delete");
    private static final int MAX_DRAFTS = 200;
    private static final int MAX_DRAFTS_PER_OPERATION = 12;

    private final PlatformProperties properties;
    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());

    public BoundaryDraftDeriver(PlatformProperties properties) {
        this.properties = properties;
    }

    /** 派生草稿；tier 为空表示全部 tier，默认跳过会写数据的接口（x-test-mutating）。 */
    public BoundaryDraftReport derive(String tier, boolean includeMutating) throws IOException {
        JsonNode root = yaml.readTree(Locations.readText(properties.getOpenApiPath()));
        String normalizedTier = tier == null || tier.isBlank() ? null : tier.trim();
        List<BoundaryDraft> drafts = new ArrayList<>();

        root.path("paths").fields().forEachRemaining(pathEntry -> {
            String path = pathEntry.getKey();
            for (String method : METHODS) {
                JsonNode operation = pathEntry.getValue().get(method);
                if (operation == null || operation.isNull()) {
                    continue;
                }
                String operationTier = operation.path("x-test-tier").asText("unclassified");
                if (normalizedTier != null && !operationTier.equalsIgnoreCase(normalizedTier)) {
                    continue;
                }
                if (!includeMutating && operation.path("x-test-mutating").asBoolean(false)) {
                    continue;
                }
                String auth = auth(operation, path);
                List<BoundaryDraft> current = new ArrayList<>();
                deriveQueryParameters(root, operation, method.toUpperCase(), path, auth, operationTier, current);
                deriveBody(root, operation, method.toUpperCase(), path, auth, operationTier, current);
                current.stream().limit(MAX_DRAFTS_PER_OPERATION).forEach(drafts::add);
            }
        });

        List<BoundaryDraft> capped = drafts.size() > MAX_DRAFTS ? drafts.subList(0, MAX_DRAFTS) : drafts;
        List<BoundaryDraft> numbered = new ArrayList<>();
        int index = 1;
        for (BoundaryDraft draft : capped) {
            numbered.add(new BoundaryDraft(String.format("DRAFT-%03d %s", index++, draft.name()),
                    draft.method(), draft.path(), draft.auth(), draft.tier(), draft.body(),
                    draft.expectStatus(), draft.rule(), draft.note(), draft.reviewStatus()));
        }
        return new BoundaryDraftReport(OffsetDateTime.now(), properties.getOpenApiPath(),
                normalizedTier, includeMutating, numbered.size(), List.copyOf(numbered));
    }

    /** 把草稿报告写成 YAML 待审核清单文件（不是可直接执行的 cases 文件）。 */
    public Path writeReport(BoundaryDraftReport report, Path target) throws IOException {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("reviewRequired", true);
        root.put("generatedAt", String.valueOf(report.generatedAt()));
        root.put("source", report.source());
        root.put("note", "自动派生的边界用例草稿：人工确认 expectStatus 与前置数据后，再把条目移入 cases/*.yaml 的 cases 数组");
        root.put("drafts", report.drafts());

        Path parent = target.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        YAMLFactory factory = new YAMLFactory();
        factory.disable(YAMLGenerator.Feature.WRITE_DOC_START_MARKER);
        ObjectMapper writer = new ObjectMapper(factory);
        Files.writeString(target, writer.writeValueAsString(root), StandardCharsets.UTF_8);
        return target;
    }

    /** 认证方式：显式 security: [] 视为公开；其余按路径猜 teacher / student。 */
    private String auth(JsonNode operation, String path) {
        JsonNode security = operation.path("security");
        if (security.isArray() && security.isEmpty()) {
            return "none";
        }
        return path.startsWith("/api/teacher") ? "teacher" : "student";
    }

    /** 查询参数约束 → 草稿（路径参数不做，避免 404 与 400 混淆）。 */
    private void deriveQueryParameters(JsonNode root, JsonNode operation, String method, String path,
                                       String auth, String tier, List<BoundaryDraft> drafts) {
        for (JsonNode parameter : operation.path("parameters")) {
            if (!"query".equals(parameter.path("in").asText())) {
                continue;
            }
            String name = parameter.path("name").asText("");
            if (name.isBlank()) {
                continue;
            }
            JsonNode schema = resolve(root, parameter.path("schema"));
            if (parameter.path("required").asBoolean(false)) {
                drafts.add(new BoundaryDraft(method + " " + path + " " + name + " missing-required",
                        method, path, auth, tier, null, 400, "missing-required",
                        "必填查询参数 " + name + " 缺失，应为 400", BoundaryDraft.PENDING));
            }
            JsonNode enumValues = schema.path("enum");
            if (enumValues.isArray() && !enumValues.isEmpty()) {
                drafts.add(queryDraft(method, path, auth, tier, name, "__invalid_enum__", "enum-invalid",
                        name + " 允许 " + enumValues + "，枚举外取值应为 400"));
            }
            Integer minimum = intOrNull(schema.get("minimum"));
            if (minimum != null) {
                drafts.add(queryDraft(method, path, auth, tier, name, String.valueOf(minimum - 1),
                        "below-minimum", name + " 下限 " + minimum + "，取 " + (minimum - 1) + " 应为 400"));
            }
            Integer maximum = intOrNull(schema.get("maximum"));
            if (maximum != null) {
                drafts.add(queryDraft(method, path, auth, tier, name, String.valueOf(maximum + 1),
                        "above-maximum", name + " 上限 " + maximum + "，取 " + (maximum + 1) + " 应为 400 或夹取"));
            }
            Integer minLength = intOrNull(schema.get("minLength"));
            if (minLength != null && minLength >= 1) {
                drafts.add(queryDraft(method, path, auth, tier, name, repeat("x", minLength - 1),
                        "below-minlength", name + " 最小长度 " + minLength + "，取 " + (minLength - 1) + " 应为 400"));
            }
            Integer maxLength = intOrNull(schema.get("maxLength"));
            if (maxLength != null) {
                drafts.add(queryDraft(method, path, auth, tier, name, repeat("x", maxLength + 1),
                        "above-maxlength", name + " 最大长度 " + maxLength + "，取 " + (maxLength + 1) + " 应为 400"));
            }
        }
    }

    private BoundaryDraft queryDraft(String method, String path, String auth, String tier,
                                     String paramName, String value, String rule, String note) {
        String requestPath = path + "?" + paramName + "=" + value;
        return new BoundaryDraft(method + " " + path + " " + paramName + "=" + abbreviate(value) + " " + rule,
                method, requestPath, auth, tier, null, 400, rule, note, BoundaryDraft.PENDING);
    }

    /** 请求体（application/json）约束 → 草稿：先用必填字段拼一个最小合法体，再逐项破坏。 */
    private void deriveBody(JsonNode root, JsonNode operation, String method, String path,
                            String auth, String tier, List<BoundaryDraft> drafts) {
        JsonNode schema = resolve(root, operation.path("requestBody")
                .path("content").path("application/json").path("schema"));
        JsonNode properties = schema.path("properties");
        if (!properties.isObject() || properties.isEmpty()) {
            return;
        }

        Set<String> required = new LinkedHashSet<>();
        for (JsonNode name : schema.path("required")) {
            required.add(name.asText());
        }
        Map<String, Object> baseBody = new LinkedHashMap<>();
        for (String name : required) {
            if (properties.has(name)) {
                baseBody.put(name, sampleValue(resolve(root, properties.get(name))));
            }
        }

        for (String name : required) {
            Map<String, Object> body = new LinkedHashMap<>(baseBody);
            body.remove(name);
            drafts.add(bodyDraft(method, path, auth, tier, name, body, "missing-required",
                    "缺少必填字段 " + name + "，应为 400"));
        }

        for (String name : required) {
            JsonNode propertySchema = resolve(root, properties.get(name));
            JsonNode enumValues = propertySchema.path("enum");
            if (enumValues.isArray() && !enumValues.isEmpty()) {
                drafts.add(withProperty(method, path, auth, tier, baseBody, name, "__invalid_enum__",
                        "enum-invalid", name + " 允许 " + enumValues + "，枚举外取值应为 400"));
            }
            Integer minimum = intOrNull(propertySchema.get("minimum"));
            if (minimum != null) {
                drafts.add(withProperty(method, path, auth, tier, baseBody, name, minimum - 1,
                        "below-minimum", name + " 下限 " + minimum + "，取 " + (minimum - 1) + " 应为 400"));
            }
            Integer maximum = intOrNull(propertySchema.get("maximum"));
            if (maximum != null) {
                drafts.add(withProperty(method, path, auth, tier, baseBody, name, maximum + 1,
                        "above-maximum", name + " 上限 " + maximum + "，取 " + (maximum + 1) + " 应为 400"));
            }
            Integer minLength = intOrNull(propertySchema.get("minLength"));
            if (minLength != null && minLength >= 1) {
                drafts.add(withProperty(method, path, auth, tier, baseBody, name, repeat("x", minLength - 1),
                        "below-minlength", name + " 最小长度 " + minLength + "，取 " + (minLength - 1) + " 应为 400"));
            }
            Integer maxLength = intOrNull(propertySchema.get("maxLength"));
            if (maxLength != null) {
                drafts.add(withProperty(method, path, auth, tier, baseBody, name, repeat("x", maxLength + 1),
                        "above-maxlength", name + " 最大长度 " + maxLength + "，取 " + (maxLength + 1) + " 应为 400"));
            }
        }
    }

    private BoundaryDraft withProperty(String method, String path, String auth, String tier,
                                       Map<String, Object> baseBody, String property, Object value,
                                       String rule, String note) {
        Map<String, Object> body = new LinkedHashMap<>(baseBody);
        body.put(property, value);
        return bodyDraft(method, path, auth, tier, property + "=" + abbreviate(String.valueOf(value)),
                body, rule, note);
    }

    private BoundaryDraft bodyDraft(String method, String path, String auth, String tier, String label,
                                    Map<String, Object> body, String rule, String note) {
        return new BoundaryDraft(method + " " + path + " " + label + " " + rule, method, path, auth, tier,
                body, 400, rule, note, BoundaryDraft.PENDING);
    }

    /** 为一个必填字段造一个合法样例值（用来拼最小合法请求体）。 */
    private Object sampleValue(JsonNode schema) {
        for (String key : List.of("default", "example")) {
            if (schema.has(key)) {
                return toJava(schema.get(key));
            }
        }
        JsonNode enumValues = schema.path("enum");
        if (enumValues.isArray() && !enumValues.isEmpty()) {
            return toJava(enumValues.get(0));
        }
        String type = schema.path("type").asText("");
        switch (type) {
            case "integer", "number": {
                Integer minimum = intOrNull(schema.get("minimum"));
                if (minimum != null) {
                    return minimum;
                }
                Integer maximum = intOrNull(schema.get("maximum"));
                return maximum != null ? maximum : 1;
            }
            case "boolean":
                return Boolean.TRUE;
            case "array":
                return new ArrayList<>();
            case "object":
                return new LinkedHashMap<>();
            default: {
                Integer minLength = intOrNull(schema.get("minLength"));
                return repeat("x", minLength == null ? 1 : Math.max(1, minLength));
            }
        }
    }

    /** 解析 $ref（仅本地 #/components/...）与 allOf（合并 properties / required）。 */
    private JsonNode resolve(JsonNode root, JsonNode schema) {
        if (schema == null || schema.isMissingNode() || schema.isNull()) {
            return JsonNodeFactory.instance.objectNode();
        }
        JsonNode current = schema;
        int guard = 0;
        while (current.has("$ref") && guard++ < 5) {
            String ref = current.path("$ref").asText("");
            if (!ref.startsWith("#/")) {
                break;
            }
            JsonNode target = root.at(ref.substring(1));
            if (target.isMissingNode()) {
                break;
            }
            current = target;
        }
        JsonNode allOf = current.get("allOf");
        if (allOf != null && allOf.isArray()) {
            ObjectNode merged = JsonNodeFactory.instance.objectNode();
            ObjectNode mergedProperties = merged.putObject("properties");
            Set<String> mergedRequired = new LinkedHashSet<>();
            for (JsonNode part : allOf) {
                JsonNode resolved = resolve(root, part);
                resolved.path("properties").fields()
                        .forEachRemaining(entry -> mergedProperties.set(entry.getKey(), entry.getValue()));
                for (JsonNode name : resolved.path("required")) {
                    mergedRequired.add(name.asText());
                }
            }
            ArrayNode requiredNode = merged.putArray("required");
            mergedRequired.forEach(requiredNode::add);
            return merged;
        }
        return current;
    }

    private Object toJava(JsonNode node) {
        try {
            return yaml.convertValue(node, Object.class);
        } catch (Exception e) {
            return node.asText();
        }
    }

    private static Integer intOrNull(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull() || !node.isNumber()) {
            return null;
        }
        return node.canConvertToInt() ? node.intValue() : null;
    }

    private static String repeat(String text, int count) {
        return text.repeat(Math.max(0, count));
    }

    private static String abbreviate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 16 ? value : value.substring(0, 16) + "…(len=" + value.length() + ")";
    }
}
