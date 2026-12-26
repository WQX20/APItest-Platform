package com.apitest.platform.casefile;

import com.apitest.platform.support.Locations;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** 读取用例 YAML（结构：顶层 cases 数组）。 */
public class CaseLoader {

    private final ObjectMapper yaml = new ObjectMapper(new YAMLFactory());

    public List<TestCaseDefinition> load(String location) throws IOException {
        JsonNode root = yaml.readTree(Locations.readText(location));
        JsonNode cases = root.path("cases");
        if (!cases.isArray()) {
            throw new IOException("用例文件缺少顶层 cases 数组: " + location);
        }

        List<TestCaseDefinition> result = new ArrayList<>();
        for (JsonNode node : cases) {
            result.add(yaml.treeToValue(node, TestCaseDefinition.class));
        }
        return result;
    }
}
