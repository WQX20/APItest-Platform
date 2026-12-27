package com.apitest.platform.report;

import com.apitest.platform.runner.CaseResult;
import com.apitest.platform.runner.RunReport;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 内存存储：进程退出即丢，保留最近 maxRuns 次（默认用于本地/单测，无需数据库）。 */
public class InMemoryReportStore implements ReportStore {

    private final int maxRuns;
    private final Map<String, StoredRun> runs = new LinkedHashMap<>();

    public InMemoryReportStore(int maxRuns) {
        this.maxRuns = Math.max(1, maxRuns);
    }

    @Override
    public synchronized String save(String suite, RunReport report) {
        String id = RunIds.next();
        runs.put(id, new StoredRun(id, suite, report));
        while (runs.size() > maxRuns) {
            runs.remove(runs.keySet().iterator().next());
        }
        return id;
    }

    @Override
    public synchronized Optional<StoredRun> find(String id) {
        return Optional.ofNullable(runs.get(id));
    }

    @Override
    public synchronized List<RunSummary> list(int limit) {
        List<RunSummary> all = new ArrayList<>();
        for (StoredRun run : runs.values()) {
            all.add(summarize(run));
        }
        java.util.Collections.reverse(all);
        int size = limit <= 0 ? all.size() : Math.min(limit, all.size());
        return new ArrayList<>(all.subList(0, size));
    }

    static RunSummary summarize(StoredRun run) {
        RunReport report = run.report();
        List<CaseResult> results = report.results() == null ? List.of() : report.results();
        return new RunSummary(run.id(), run.suite(), report.runStatus(), report.startedAt(), report.baseUrl(),
                results.size(), report.passed(), report.failed(), report.skipped());
    }
}
