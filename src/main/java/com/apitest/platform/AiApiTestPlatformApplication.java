package com.apitest.platform;

import com.apitest.platform.config.PlatformProperties;
import com.apitest.platform.runner.ReportPrinter;
import com.apitest.platform.runner.RunReport;
import com.apitest.platform.runner.SuiteRunner;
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
     * CLI 用法：platform.run-on-startup=true 时，启动后立即跑一轮 P0 套件、打印报告并以
     * 0（全部通过）/ 1（存在失败）退出。设为 false 则常驻，改用 REST 接口触发。
     */
    @Bean
    ApplicationRunner runSuiteOnStartup(PlatformProperties properties, SuiteRunner suiteRunner) {
        return args -> {
            if (!properties.isRunOnStartup()) {
                return;
            }
            RunReport report = suiteRunner.runP0Suite();
            ReportPrinter.print(report);
            System.exit(report.failed() > 0 ? 1 : 0);
        };
    }
}
