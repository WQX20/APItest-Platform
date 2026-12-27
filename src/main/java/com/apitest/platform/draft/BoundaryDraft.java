package com.apitest.platform.draft;

import java.util.Map;

/**
 * 自动派生的一条边界用例草稿（不可直接执行，需人工审核后移入 cases/）。
 *
 * @param rule         派生规则：enum-invalid / below-minimum / above-maximum / below-minlength / above-maxlength / missing-required
 * @param note         审核提示
 * @param reviewStatus 审核状态，草稿恒为 pending
 */
public record BoundaryDraft(String name, String method, String path, String auth, String tier,
                            Map<String, Object> body, Integer expectStatus,
                            String rule, String note, String reviewStatus) {

    public static final String PENDING = "pending";
}
