package com.apitest.platform.casefile;

import com.apitest.platform.support.Locations;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** 读取用例 YAML（结构：顶层 cases 数组；可选顶层 suite 声明归属套件，缺省 p0）。 */
public class CaseLoader {

    /** 用例文件：套件名 + 用例列表。 */
    public record CaseFile(String suite, List<TestCaseDefinition> cases) {
    }

    private static final String DEFAULT_SUITE = "p0";

    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());

    /** 只读用例列表（兼容旧调用）。 */
    public List<TestCaseDefinition> load(String location) throws IOException {
        return loadFile(location).cases();
    }

    public CaseFile loadFile(String location) throws IOException {
        JsonNode root = yaml.readTree(Locations.readText(location));
        JsonNode cases = root.path("cases");
        if (!cases.isArray()) {
            throw new IOException("用例文件缺少顶层 cases 数组: " + location);
        }

        List<TestCaseDefinition> result = new ArrayList<>();
        for (JsonNode node : cases) {
            result.add(yaml.treeToValue(node, TestCaseDefinition.class));
        }
        String suite = root.path("suite").asText("");
        return new CaseFile(suite == null || suite.isBlank() ? DEFAULT_SUITE : suite.trim(), result);
    }
}
