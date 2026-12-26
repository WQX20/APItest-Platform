package com.apitest.platform.openapi;

import com.apitest.platform.support.Locations;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 从 OpenAPI 3.x 文档中解析出接口清单（只取本平台需要的子集：
 * method / path / summary / x-test-tier / x-test-mutating）。
 */
public class OpenApiLoader {

    private static final List<String> SUPPORTED_METHODS = List.of("get", "post", "put", "patch", "delete");

    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());

    public List<ApiOperation> load(String location) throws IOException {
        JsonNode root = yaml.readTree(Locations.readText(location));
        JsonNode paths = root.path("paths");
        if (!paths.isObject()) {
            throw new IOException("OpenAPI 文档缺少 paths 对象: " + location);
        }

        List<ApiOperation> operations = new ArrayList<>();
        paths.fields().forEachRemaining(entry -> {
            String path = entry.getKey();
            JsonNode pathItem = entry.getValue();
            for (String method : SUPPORTED_METHODS) {
                JsonNode operation = pathItem.get(method);
                if (operation == null || operation.isNull()) {
                    continue;
                }
                operations.add(new ApiOperation(
                        method.toUpperCase(),
                        path,
                        operation.path("summary").asText(""),
                        operation.path("x-test-tier").asText("unclassified"),
                        operation.path("x-test-mutating").asBoolean(false)));
            }
        });

        operations.sort(Comparator.comparing(ApiOperation::tier).thenComparing(ApiOperation::path));
        return operations;
    }
}
