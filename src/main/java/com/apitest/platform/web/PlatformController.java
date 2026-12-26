package com.apitest.platform.web;

import com.apitest.platform.openapi.ApiOperation;
import com.apitest.platform.runner.RunReport;
import com.apitest.platform.runner.SuiteRunner;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

/**
 * 最小 REST 面：查契约里的接口清单、触发一轮 P0 套件。
 * 需要 platform.run-on-startup=false 时使用（否则进程跑完即退出）。
 */
@RestController
@RequestMapping("/api")
public class PlatformController {

    private final SuiteRunner suiteRunner;

    public PlatformController(SuiteRunner suiteRunner) {
        this.suiteRunner = suiteRunner;
    }

    @GetMapping("/operations")
    public List<ApiOperation> operations(@RequestParam(required = false) String tier) throws IOException {
        List<ApiOperation> all = suiteRunner.operations();
        if (tier == null || tier.isBlank()) {
            return all;
        }
        return all.stream().filter(operation -> operation.tier().equalsIgnoreCase(tier)).toList();
    }

    @PostMapping("/runs/p0")
    public RunReport runP0() {
        return suiteRunner.runP0Suite();
    }
}
