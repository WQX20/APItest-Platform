package com.apitest.platform;

import com.apitest.platform.config.PlatformProperties;
import com.apitest.platform.report.RunService;
import com.apitest.platform.report.StoredRun;
import com.apitest.platform.runner.ReportPrinter;
import com.apitest.platform.runner.RunReport;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
@EnableConfigurationProperties(PlatformProperties.class)
public class AiApiTestPlatformApplication {

    public static void main(String[] args) {
        SpringApplication.run(AiApiTestPlatformApplication.class, args);
    }

    /**
     * CLI 用法：platform.run-on-startup=true 时，启动后立即跑一轮套件（platform.case-suite，默认 p0）、
     * 打印报告并以 0（全部通过）/ 1（存在失败）/ 2（环境不可用，未执行用例）退出。
     * 设为 false 则常驻，改用 REST 接口触发。
     */
    @Bean
    ApplicationRunner runSuiteOnStartup(PlatformProperties properties, RunService runService) {
        return args -> {
            if (!properties.isRunOnStartup()) {
                return;
            }
            StoredRun run = runService.runSuite(properties.getCaseSuite());
            RunReport report = run.report();
            System.out.println("runId: " + run.id() + "  suite: " + run.suite());
            ReportPrinter.print(report);
            if (!report.environmentAvailable()) {
                System.exit(2);
            }
            System.exit(report.failed() > 0 ? 1 : 0);
        };
    }
}
