package com.apitest.platform.report;

import com.apitest.platform.runner.RunReport;

import java.util.List;
import java.util.Optional;

/** 执行结果存储：默认内存（最近 N 次），配置了 JDBC URL 时落 MySQL。 */
public interface ReportStore {

    /** 保存一次执行，返回 runId。 */
    String save(String suite, RunReport report);

    Optional<StoredRun> find(String id);

    List<RunSummary> list(int limit);
}
