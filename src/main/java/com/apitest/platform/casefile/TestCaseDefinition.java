package com.apitest.platform.casefile;

import java.util.List;
import java.util.Map;

/**
 * 一条待执行的接口用例（来自用例 YAML）。
 *
 * @param name         用例名称
 * @param method       HTTP 方法
 * @param path         路径（可带查询串），支持 {{unique}} 与 {{var}} 占位符
 * @param auth         none（默认）/ student / teacher
 * @param body         请求体（自动序列化为 JSON），支持 {{unique}} 与 {{var}} 占位符
 * @param expectStatus 期望状态码
 * @param assertions   断言列表
 * @param extract      断言通过后从响应抽取运行期变量：变量名 -> 响应 JSON 路径（如 sessionId: sessionId）
 * @param form         multipart/form-data 的文本字段（与 multipart 一起决定走 multipart 请求）
 * @param multipart    multipart/form-data 的文件字段：字段名 -> 文件部件
 * @param expectHeaders 期望响应头包含的文本：头名 -> 期望子串（如 Content-Disposition -> attachment）
 */
public record TestCaseDefinition(
        String name,
        String method,
        String path,
        String auth,
        Map<String, Object> body,
        Integer expectStatus,
        List<Assertion> assertions,
        Map<String, String> extract,
        Map<String, String> form,
        Map<String, MultipartFile> multipart,
        Map<String, String> expectHeaders) {

    public String authOrDefault() {
        return auth == null || auth.isBlank() ? "none" : auth;
    }

    /** extract 未配置时返回空 Map，避免调用方做 null 判断。 */
    public Map<String, String> extractOrEmpty() {
        return extract == null ? Map.of() : extract;
    }

    public Map<String, String> formOrEmpty() {
        return form == null ? Map.of() : form;
    }

    public Map<String, MultipartFile> multipartOrEmpty() {
        return multipart == null ? Map.of() : multipart;
    }

    public Map<String, String> expectHeadersOrEmpty() {
        return expectHeaders == null ? Map.of() : expectHeaders;
    }

    /** 有文件部件或文本字段时按 multipart/form-data 发送。 */
    public boolean isMultipart() {
        return !multipartOrEmpty().isEmpty() || !formOrEmpty().isEmpty();
    }
}
