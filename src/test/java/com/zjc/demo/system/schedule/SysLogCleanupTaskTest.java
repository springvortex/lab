package com.zjc.demo.system.schedule;

import static org.assertj.core.api.Assertions.assertThat;

import com.zjc.demo.system.entity.SysApiLog;
import com.zjc.demo.system.entity.SysErrorLog;
import com.zjc.demo.system.service.SysApiLogService;
import com.zjc.demo.system.service.SysErrorLogService;
import jakarta.annotation.Resource;
import java.time.LocalDateTime;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 日志清理任务集成测试（Testcontainers 一次性库，Flyway 全量迁移建表，无 Docker 自动跳过）：
 * 验证过期行物理删除、新鲜行保留、软删行同样被清理（原生 SQL 绕过 MP 逻辑删除的核心价值）。
 *
 * <p>
 * 任务按 180 天默认保留期计算，用例数据用 now-200 天（过期）与 now-10 天（保留）构造。
 *
 * @author jiancai.zhong
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("日志清理任务集成（Testcontainers 一次性库）")
class SysLogCleanupTaskTest {

    /**
     * 一次性数据库容器，版本与生产 PostgreSQL 对齐；{@code @ServiceConnection} 自动装配数据源。
     */
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");

    @Resource
    private LogCleanupTask cleanupTask;

    @Resource
    private SysApiLogService apiLogService;

    @Resource
    private SysErrorLogService errorLogService;

    @Resource
    private DataSource dataSource;

    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        cleanUp();
    }

    @AfterEach
    void tearDown() {
        cleanUp();
    }

    @Test
    @DisplayName("清理：过期行物理删除，新鲜行保留，重复执行幂等")
    void cleanupDeletesOnlyExpiredRows() {
        insertApiLog("it-api-expired", LocalDateTime.now().minusDays(200));
        insertApiLog("it-api-fresh", LocalDateTime.now().minusDays(10));
        insertErrorLog("it-error-expired", LocalDateTime.now().minusDays(200));
        insertErrorLog("it-error-fresh", LocalDateTime.now().minusDays(10));

        cleanupTask.cleanupExpiredLogs();

        assertThat(apiLogService.count()).isEqualTo(1);
        assertThat(errorLogService.count()).isEqualTo(1);

        // 二次执行无变化：清空即返回 0，任务幂等
        cleanupTask.cleanupExpiredLogs();
        assertThat(apiLogService.count()).isEqualTo(1);
        assertThat(errorLogService.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("清理：软删行（deleted=1）同样被物理删除——原生 SQL 不受 MP 逻辑删除拦截")
    void cleanupAlsoRemovesLogicallyDeletedRows() {
        insertApiLog("it-api-soft-deleted", LocalDateTime.now().minusDays(200));
        insertErrorLog("it-error-soft-deleted", LocalDateTime.now().minusDays(200));
        // 模拟早已被逻辑删除的行：MP 的查询与 count 都会过滤它们，只有原生 SQL 清理能触达
        jdbc.update("UPDATE sys_api_log SET deleted = 1 WHERE trace_id = 'it-api-soft-deleted'");
        jdbc.update("UPDATE sys_error_log SET deleted = 1 WHERE trace_id = 'it-error-soft-deleted'");

        cleanupTask.cleanupExpiredLogs();

        // JdbcTemplate 直数物理行：MP 的 count 看不见软删行，断言必须绕开它
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_api_log", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_error_log", Integer.class)).isZero();
    }

    private void insertApiLog(String traceId, LocalDateTime requestTime) {
        SysApiLog entity = new SysApiLog();
        entity.setTraceId(traceId);
        entity.setRequestUri("/api/it/" + traceId);
        entity.setRequestMethod("GET");
        entity.setHttpStatus(200);
        entity.setSuccess(true);
        entity.setRequestTime(requestTime);
        apiLogService.save(entity);
    }

    private void insertErrorLog(String traceId, LocalDateTime errorTime) {
        SysErrorLog entity = new SysErrorLog();
        entity.setTraceId(traceId);
        entity.setRequestUri("/api/it/" + traceId);
        entity.setRequestMethod("GET");
        entity.setErrorSource("SOURCE_SYSTEM");
        entity.setErrorType("java.lang.RuntimeException");
        entity.setErrorCode(500);
        entity.setHttpStatus(500);
        entity.setErrorMessage("it-error");
        entity.setErrorTime(errorTime);
        errorLogService.save(entity);
    }

    private void cleanUp() {
        jdbc.update("DELETE FROM sys_api_log WHERE trace_id LIKE 'it-%'");
        jdbc.update("DELETE FROM sys_error_log WHERE trace_id LIKE 'it-%'");
    }
}
