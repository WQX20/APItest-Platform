package com.apitest.platform.config;

import com.apitest.platform.casefile.CaseLoader;
import com.apitest.platform.openapi.OpenApiLoader;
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
}
