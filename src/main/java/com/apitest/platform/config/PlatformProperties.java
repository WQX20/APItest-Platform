package com.apitest.platform.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

@ConfigurationProperties(prefix = "platform")
public class PlatformProperties {

    /** 被测服务地址，例如 http://localhost:3101 */
    private String baseUrl = "http://localhost:3101";

    /** OpenAPI 契约位置，支持 classpath: 前缀或磁盘路径 */
    private String openApiPath = "classpath:api-specs/nmr-platform-openapi.yaml";

    /** 用例文件位置，支持 classpath: 前缀或磁盘路径（单文件，兼容旧配置；casesPaths 非空时以 casesPaths 为准） */
    private String casesPath = "classpath:cases/p0-smoke.yaml";

    /** 用例文件列表：每个 YAML 根上可用 suite: p1 声明归属套件（缺省归 p0） */
    private List<String> casesPaths = new ArrayList<>();

    /** CLI 默认执行的套件名（p0 / p1 ...） */
    private String caseSuite = "p0";

    /** true = 启动后跑一轮 P0 套件并退出 */
    private boolean runOnStartup = true;

    private int connectTimeoutSeconds = 3;

    private int requestTimeoutSeconds = 10;

    private int maxResponseChars = 200000;

    /** true = 跑套件前先探活 GET /health，不通过则整轮标 ENV_UNAVAILABLE（退出码 2） */
    private boolean healthCheckOnRun = true;

    /** 教师账号用户名：只从环境变量 NMR_TEACHER_USERNAME 注入，为空则 teacher 用例 SKIP */
    private String teacherUsername = "";

    /** 教师账号密码：只从环境变量 NMR_TEACHER_PASSWORD 注入，不要写进仓库 */
    private String teacherPassword = "";

    /** true = 以 MCP stdio 模式运行（stdin/stdout 传 JSON-RPC，日志走 stderr） */
    private boolean mcpStdio = false;

    /** MCP 审计日志文件路径：每次请求追加一行；留空则不写审计日志 */
    private String mcpAuditLogPath = "logs/mcp-calls.log";

    /** 执行结果存储：jdbcUrl 为空时用内存（最近 N 次），配置后落 MySQL */
    private ReportStore reportStore = new ReportStore();

    public ReportStore getReportStore() {
        return reportStore;
    }

    public void setReportStore(ReportStore reportStore) {
        this.reportStore = reportStore;
    }

    /** 执行结果存储配置。 */
    public static class ReportStore {

        /** JDBC URL，如 jdbc:mysql://127.0.0.1:3306/api_test_platform?...；为空则用内存存储 */
        private String jdbcUrl = "";

        private String username = "";

        private String password = "";

        /** 内存存储保留的最近执行数 */
        private int inMemoryMaxRuns = 50;

        public String getJdbcUrl() {
            return jdbcUrl;
        }

        public void setJdbcUrl(String jdbcUrl) {
            this.jdbcUrl = jdbcUrl;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public int getInMemoryMaxRuns() {
            return inMemoryMaxRuns;
        }

        public void setInMemoryMaxRuns(int inMemoryMaxRuns) {
            this.inMemoryMaxRuns = inMemoryMaxRuns;
        }

        public boolean isJdbc() {
            return jdbcUrl != null && !jdbcUrl.isBlank();
        }
    }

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

    public List<String> getCasesPaths() {
        return casesPaths;
    }

    public void setCasesPaths(List<String> casesPaths) {
        this.casesPaths = casesPaths;
    }

    public String getCaseSuite() {
        return caseSuite;
    }

    public void setCaseSuite(String caseSuite) {
        this.caseSuite = caseSuite;
    }

    /** 实际要读的用例文件列表：casesPaths 非空用它，否则退回到单个 casesPath。 */
    public List<String> effectiveCasesPaths() {
        if (casesPaths != null && !casesPaths.isEmpty()) {
            return casesPaths;
        }
        return casesPath == null || casesPath.isBlank() ? List.of() : List.of(casesPath);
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

    public boolean isHealthCheckOnRun() {
        return healthCheckOnRun;
    }

    public void setHealthCheckOnRun(boolean healthCheckOnRun) {
        this.healthCheckOnRun = healthCheckOnRun;
    }

    public String getTeacherUsername() {
        return teacherUsername;
    }

    public void setTeacherUsername(String teacherUsername) {
        this.teacherUsername = teacherUsername;
    }

    public String getTeacherPassword() {
        return teacherPassword;
    }

    public void setTeacherPassword(String teacherPassword) {
        this.teacherPassword = teacherPassword;
    }

    public boolean isMcpStdio() {
        return mcpStdio;
    }

    public void setMcpStdio(boolean mcpStdio) {
        this.mcpStdio = mcpStdio;
    }

    public String getMcpAuditLogPath() {
        return mcpAuditLogPath;
    }

    public void setMcpAuditLogPath(String mcpAuditLogPath) {
        this.mcpAuditLogPath = mcpAuditLogPath;
    }
}
