package com.apitest.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "platform")
public class PlatformProperties {

    /** 被测服务地址，例如 http://localhost:3101 */
    private String baseUrl = "http://localhost:3101";

    /** OpenAPI 契约位置，支持 classpath: 前缀或磁盘路径 */
    private String openApiPath = "classpath:api-specs/nmr-platform-openapi.yaml";

    /** 用例文件位置，支持 classpath: 前缀或磁盘路径 */
    private String casesPath = "classpath:cases/p0-smoke.yaml";

    /** true = 启动后跑一轮 P0 套件并退出 */
    private boolean runOnStartup = true;

    private int connectTimeoutSeconds = 3;

    private int requestTimeoutSeconds = 10;

    private int maxResponseChars = 200000;

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getOpenApiPath() {
        return openApiPath;
    }

    public void setOpenApiPath(String openApiPath) {
        this.openApiPath = openApiPath;
    }

    public String getCasesPath() {
        return casesPath;
    }

    public void setCasesPath(String casesPath) {
        this.casesPath = casesPath;
    }

    public boolean isRunOnStartup() {
        return runOnStartup;
    }

    public void setRunOnStartup(boolean runOnStartup) {
        this.runOnStartup = runOnStartup;
    }

    public int getConnectTimeoutSeconds() {
        return connectTimeoutSeconds;
    }

    public void setConnectTimeoutSeconds(int connectTimeoutSeconds) {
        this.connectTimeoutSeconds = connectTimeoutSeconds;
    }

    public int getRequestTimeoutSeconds() {
        return requestTimeoutSeconds;
    }

    public void setRequestTimeoutSeconds(int requestTimeoutSeconds) {
        this.requestTimeoutSeconds = requestTimeoutSeconds;
    }

    public int getMaxResponseChars() {
        return maxResponseChars;
    }

    public void setMaxResponseChars(int maxResponseChars) {
        this.maxResponseChars = maxResponseChars;
    }
}
