package com.apitest.platform.report;

import com.apitest.platform.runner.RunReport;
import com.apitest.platform.runner.SuiteRunner;

import java.util.List;
import java.util.Optional;

/** 套件执行 + 结果落库的统一入口（CLI 与 REST 共用）。 */
public class RunService {

    private final SuiteRunner suiteRunner;
    private final ReportStore reportStore;

    public RunService(SuiteRunner suiteRunner, ReportStore reportStore) {
        this.suiteRunner = suiteRunner;
        this.reportStore = reportStore;
    }

    /** 跑一轮套件并把结果存档，返回 runId + 报告。 */
    public StoredRun runSuite(String suite) {
        RunReport report = suiteRunner.runSuite(suite);
        String suiteName = suite == null || suite.isBlank() ? "p0" : suite.trim();
        String runId = reportStore.save(suiteName, report);
        return new StoredRun(runId, suiteName, report);
    }

    public Optional<StoredRun> find(String runId) {
        return reportStore.find(runId);
    }

    public List<RunSummary> list(int limit) {
        return reportStore.list(limit);
    }
}
