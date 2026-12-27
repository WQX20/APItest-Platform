package com.apitest.platform.mcp;


import com.apitest.platform.config.PlatformProperties;
import com.apitest.platform.draft.BoundaryDraftDeriver;
import com.apitest.platform.report.RunService;
import com.apitest.platform.runner.SuiteRunner;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * MCP stdio 模式装配：platform.mcp-stdio=true 时，启动后阻塞读 stdin、按行处理 JSON-RPC，直到 EOF。
 * 建议同时传 --platform.run-on-startup=false --spring.main.web-application-type=none。
 */
@Configuration
public class McpConfiguration {

    @Bean
    ApplicationRunner mcpStdioRunner(PlatformProperties properties, SuiteRunner suiteRunner,
                                     RunService runService, BoundaryDraftDeriver draftDeriver) {
        return args -> {
            if (!properties.isMcpStdio()) {
                return;
            }
            new McpStdioServer(suiteRunner, runService, draftDeriver).run();
            System.exit(0);
        };
    }
}
