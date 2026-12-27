package com.apitest.platform.runner;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 渲染用例模板里的 {{...}} 占位符：
 * {{unique}} 是每轮运行生成的唯一后缀，其余 {{name}} 取运行期变量表（由前置用例的 extract 产出）。
 */
public final class TemplateVars {

    /** 内置占位符：每轮运行唯一后缀。 */
    public static final String UNIQUE = "unique";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{\\{\\s*([^{}]+?)\\s*\\}\\}");

    private TemplateVars() {
    }

    /** 找出第一个取值不了的占位符名；全部就绪返回 empty。 */
    public static Optional<String> firstUnset(String template, Map<String, String> vars) {
        if (template == null || template.isBlank()) {
            return Optional.empty();
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        while (matcher.find()) {
            String name = matcher.group(1);
            if (!UNIQUE.equals(name) && !has(vars, name)) {
                return Optional.of(name);
            }
        }
        return Optional.empty();
    }

    /** 递归检查 Map / List / String 里的占位符是否都就绪。 */
    public static Optional<String> firstUnsetInObject(Object value, Map<String, String> vars) {
        if (value instanceof String text) {
            return firstUnset(text, vars);
        }
        if (value instanceof Map<?, ?> map) {
            for (Object item : map.values()) {
                Optional<String> unset = firstUnsetInObject(item, vars);
                if (unset.isPresent()) {
                    return unset;
                }
            }
        } else if (value instanceof List<?> list) {
            for (Object item : list) {
                Optional<String> unset = firstUnsetInObject(item, vars);
                if (unset.isPresent()) {
                    return unset;
                }
            }
        }
        return Optional.empty();
    }

    /** 渲染字符串模板；未就绪的占位符替换为空串（调用方应先用 firstUnset 判定是否 SKIP）。 */
    public static String render(String template, String unique, Map<String, String> vars) {
        if (template == null || template.isBlank()) {
            return template;
        }
        Matcher matcher = PLACEHOLDER.matcher(template);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String name = matcher.group(1);
            String value = UNIQUE.equals(name) ? unique : (vars == null ? null : vars.get(name));
            matcher.appendReplacement(out, Matcher.quoteReplacement(value == null ? "" : value));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** 递归渲染请求体 Map / List / String 里的占位符，其它类型原样返回。 */
    public static Object renderObject(Object value, String unique, Map<String, String> vars) {
        if (value instanceof String text) {
            return render(text, unique, vars);
        }
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> rendered = new LinkedHashMap<>();
            map.forEach((key, item) -> rendered.put(String.valueOf(key), renderObject(item, unique, vars)));
            return rendered;
        }
        if (value instanceof List<?> list) {
            List<Object> rendered = new ArrayList<>(list.size());
            for (Object item : list) {
                rendered.add(renderObject(item, unique, vars));
            }
            return rendered;
        }
        return value;
    }

    private static boolean has(Map<String, String> vars, String name) {
        if (vars == null) {
            return false;
        }
        String value = vars.get(name);
        return value != null && !value.isEmpty();
    }
}
