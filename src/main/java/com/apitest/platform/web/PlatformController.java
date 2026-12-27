package com.apitest.platform.web;

import com.apitest.platform.coverage.CoverageReport;
import com.apitest.platform.draft.BoundaryDraftDeriver;
import com.apitest.platform.draft.BoundaryDraftReport;
import com.apitest.platform.openapi.ApiOperation;
import com.apitest.platform.report.RunService;
import com.apitest.platform.report.RunSummary;
import com.apitest.platform.report.StoredRun;
import com.apitest.platform.runner.SuiteRunner;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * 最小 REST 面：查契约接口清单、查用例覆盖率、触发套件、查历史执行、派生边界用例草稿。
 * 需要 platform.run-on-startup=false 时使用（否则进程跑完即退出）。
 */
@RestController
@RequestMapping("/api")
public class PlatformController {

    private final SuiteRunner suiteRunner;
    private final RunService runService;
    private final BoundaryDraftDeriver draftDeriver;

    public PlatformController(SuiteRunner suiteRunner, RunService runService, BoundaryDraftDeriver draftDeriver) {
        this.suiteRunner = suiteRunner;
        this.runService = runService;
        this.draftDeriver = draftDeriver;
    }

    @GetMapping("/operations")
    public List<ApiOperation> operations(@RequestParam(required = false) String tier) throws IOException {
        List<ApiOperation> all = suiteRunner.operations();
        if (tier == null || tier.isBlank()) {
            return all;
        }
        return all.stream().filter(operation -> operation.tier().equalsIgnoreCase(tier)).toList();
    }

    @GetMapping("/coverage")
    public CoverageReport coverage(@RequestParam(required = false) String tier) throws IOException {
        return suiteRunner.coverage(tier);
    }

    /** 跑一轮套件并把结果存档（p0 / p1 ...）。 */
    @PostMapping("/runs/{suite}")
    public StoredRun runSuite(@PathVariable String suite) {
        return runService.runSuite(suite);
    }

    /**
     * 从 OpenAPI 约束派生边界用例草稿（待人工审核清单）。
     * writeTo 可选：给了就把清单写成 YAML 文件（不是可直接执行的 cases 文件）。
     */
    @GetMapping("/drafts/boundary")
    public BoundaryDraftReport boundaryDrafts(@RequestParam(required = false) String tier,
                                              @RequestParam(defaultValue = "false") boolean includeMutating,
                                              @RequestParam(required = false) String writeTo) throws IOException {
        BoundaryDraftReport report = draftDeriver.derive(tier, includeMutating);
        if (writeTo != null && !writeTo.isBlank()) {
            draftDeriver.writeReport(report, Path.of(writeTo));
        }
        return report;
    }

    /** 历史执行列表（按时间倒序）。 */
    @GetMapping("/runs")
    public List<RunSummary> runs(@RequestParam(defaultValue = "20") int limit) {
        return runService.list(limit);
    }

    /** 按 runId 查一次执行的完整报告。 */
    @GetMapping("/runs/{runId}")
    public ResponseEntity<StoredRun> run(@PathVariable String runId) {
        return runService.find(runId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.notFound().build());
    }
}
