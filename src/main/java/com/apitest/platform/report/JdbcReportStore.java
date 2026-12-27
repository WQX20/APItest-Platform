package com.apitest.platform.report;

import com.apitest.platform.runner.CaseResult;
import com.apitest.platform.runner.RunReport;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** MySQL 存储（纯 JDBC + DriverManager，不引入 Spring JDBC/Hikari）：构造时自动建表。 */
public class JdbcReportStore implements ReportStore {

    private static final String CREATE_RUNS = """
            CREATE TABLE IF NOT EXISTS suite_runs (
              id VARCHAR(40) PRIMARY KEY,
              suite VARCHAR(64) NOT NULL,
              base_url VARCHAR(255) NOT NULL,
              run_status VARCHAR(32) NOT NULL,
              environment_detail VARCHAR(1024),
              started_at VARCHAR(40) NOT NULL,
              total_count INT NOT NULL,
              passed_count INT NOT NULL,
              failed_count INT NOT NULL,
              skipped_count INT NOT NULL,
              created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
              INDEX idx_suite_runs_created (created_at)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
            """;

    private static final String CREATE_RESULTS = """
            CREATE TABLE IF NOT EXISTS case_results (
              run_id VARCHAR(40) NOT NULL,
              seq INT NOT NULL,
              name VARCHAR(255) NOT NULL,
              status VARCHAR(16) NOT NULL,
              http_status INT NOT NULL,
              duration_ms BIGINT NOT NULL,
              detail VARCHAR(4096),
              PRIMARY KEY (run_id, seq)
            ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4
            """;

    private final String jdbcUrl;
    private final String username;
    private final String password;

    public JdbcReportStore(String jdbcUrl, String username, String password) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        initSchema();
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(jdbcUrl, username, password);
    }

    private void initSchema() {
        try (Connection connection = connect(); Statement statement = connection.createStatement()) {
            statement.execute(CREATE_RUNS);
            statement.execute(CREATE_RESULTS);
        } catch (SQLException e) {
            throw new IllegalStateException("初始化执行结果表失败: " + e.getMessage(), e);
        }
    }

    @Override
    public String save(String suite, RunReport report) {
        String id = RunIds.next();
        List<CaseResult> results = report.results() == null ? List.of() : report.results();
        try (Connection connection = connect()) {
            connection.setAutoCommit(false);
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO suite_runs (id, suite, base_url, run_status, environment_detail, started_at,"
                            + " total_count, passed_count, failed_count, skipped_count)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                insert.setString(1, id);
                insert.setString(2, suite == null ? "" : suite);
                insert.setString(3, truncate(report.baseUrl(), 250));
                insert.setString(4, report.runStatus());
                insert.setString(5, truncate(report.environmentDetail(), 1000));
                insert.setString(6, String.valueOf(report.startedAt()));
                insert.setInt(7, results.size());
                insert.setInt(8, (int) report.passed());
                insert.setInt(9, (int) report.failed());
                insert.setInt(10, (int) report.skipped());
                insert.executeUpdate();
            }
            try (PreparedStatement insert = connection.prepareStatement(
                    "INSERT INTO case_results (run_id, seq, name, status, http_status, duration_ms, detail)"
                            + " VALUES (?, ?, ?, ?, ?, ?, ?)")) {
                int seq = 0;
                for (CaseResult result : results) {
                    insert.setString(1, id);
                    insert.setInt(2, seq++);
                    insert.setString(3, truncate(result.name(), 250));
                    insert.setString(4, result.status());
                    insert.setInt(5, result.httpStatus());
                    insert.setLong(6, result.durationMs());
                    insert.setString(7, truncate(result.detail(), 4000));
                    insert.addBatch();
                }
                insert.executeBatch();
            }
            connection.commit();
        } catch (SQLException e) {
            throw new IllegalStateException("保存执行结果失败: " + e.getMessage(), e);
        }
        return id;
    }

    @Override
    public Optional<StoredRun> find(String id) {
        try (Connection connection = connect()) {
            try (PreparedStatement query = connection.prepareStatement(
                    "SELECT suite, base_url, run_status, environment_detail, started_at"
                            + " FROM suite_runs WHERE id = ?")) {
                query.setString(1, id);
                try (ResultSet rows = query.executeQuery()) {
                    if (!rows.next()) {
                        return Optional.empty();
                    }
                    String suite = rows.getString("suite");
                    RunReport report = new RunReport(
                            OffsetDateTime.parse(rows.getString("started_at")),
                            rows.getString("base_url"),
                            rows.getString("run_status"),
                            rows.getString("environment_detail"),
                            loadResults(connection, id));
                    return Optional.of(new StoredRun(id, suite, report));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询执行结果失败: " + e.getMessage(), e);
        }
    }

    private List<CaseResult> loadResults(Connection connection, String runId) throws SQLException {
        List<CaseResult> results = new ArrayList<>();
        try (PreparedStatement query = connection.prepareStatement(
                "SELECT name, status, http_status, duration_ms, detail FROM case_results"
                        + " WHERE run_id = ? ORDER BY seq")) {
            query.setString(1, runId);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    results.add(new CaseResult(rows.getString("name"), rows.getString("status"),
                            rows.getInt("http_status"), rows.getString("detail"), rows.getLong("duration_ms")));
                }
            }
        }
        return results;
    }

    @Override
    public List<RunSummary> list(int limit) {
        int size = limit <= 0 ? 20 : limit;
        List<RunSummary> summaries = new ArrayList<>();
        try (Connection connection = connect();
             PreparedStatement query = connection.prepareStatement(
                     "SELECT id, suite, run_status, started_at, base_url, total_count, passed_count,"
                             + " failed_count, skipped_count FROM suite_runs"
                             + " ORDER BY created_at DESC, id DESC LIMIT ?")) {
            query.setInt(1, size);
            try (ResultSet rows = query.executeQuery()) {
                while (rows.next()) {
                    summaries.add(new RunSummary(
                            rows.getString("id"),
                            rows.getString("suite"),
                            rows.getString("run_status"),
                            OffsetDateTime.parse(rows.getString("started_at")),
                            rows.getString("base_url"),
                            rows.getInt("total_count"),
                            rows.getInt("passed_count"),
                            rows.getInt("failed_count"),
                            rows.getInt("skipped_count")));
                }
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询执行列表失败: " + e.getMessage(), e);
        }
        return summaries;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
