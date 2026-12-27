package com.apitest.platform.config;

import com.apitest.platform.casefile.CaseLoader;
import com.apitest.platform.draft.BoundaryDraftDeriver;
import com.apitest.platform.openapi.OpenApiLoader;
import com.apitest.platform.report.InMemoryReportStore;
import com.apitest.platform.report.JdbcReportStore;
import com.apitest.platform.report.ReportStore;
import com.apitest.platform.report.RunService;
import com.apitest.platform.runner.HttpExecutor;
import com.apitest.platform.runner.SuiteRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PlatformConfiguration {

    @Bean
    public OpenApiLoader openApiLoader() {
        return new OpenApiLoader();
    }

    @Bean
    public CaseLoader caseLoader() {
        return new CaseLoader();
    }

    @Bean
    public HttpExecutor httpExecutor(PlatformProperties properties) {
        return new HttpExecutor(properties.getConnectTimeoutSeconds(),
                properties.getRequestTimeoutSeconds(),
                properties.getMaxResponseChars());
    }

    @Bean
    public SuiteRunner suiteRunner(PlatformProperties properties, OpenApiLoader openApiLoader,
                                   CaseLoader caseLoader, HttpExecutor httpExecutor) {
        return new SuiteRunner(properties, openApiLoader, caseLoader, httpExecutor);
    }

    /** 结果存储：配了 jdbc-url 落 MySQL，否则内存（最近 N 次）。 */
    @Bean
    public ReportStore reportStore(PlatformProperties properties) {
        PlatformProperties.ReportStore config = properties.getReportStore();
        if (config != null && config.isJdbc()) {
            return new JdbcReportStore(config.getJdbcUrl(), config.getUsername(), config.getPassword());
        }
        int maxRuns = config == null ? 50 : config.getInMemoryMaxRuns();
        return new InMemoryReportStore(maxRuns);
    }

    @Bean
    public RunService runService(SuiteRunner suiteRunner, ReportStore reportStore) {
        return new RunService(suiteRunner, reportStore);
    }

    @Bean
    public BoundaryDraftDeriver boundaryDraftDeriver(PlatformProperties properties) {
        return new BoundaryDraftDeriver(properties);
    }
}
