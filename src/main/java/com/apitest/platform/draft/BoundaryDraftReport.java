package com.apitest.platform.draft;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 边界用例草稿报告（待人工审核清单）。
 *
 * @param source 契约位置
 * @param total  草稿条数
 */
public record BoundaryDraftReport(OffsetDateTime generatedAt, String source, String tier,
                                  boolean includeMutating, int total, List<BoundaryDraft> drafts) {
}
