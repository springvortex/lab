package com.zjc.demo.system.mapper;

import static org.assertj.core.api.Assertions.assertThat;

import com.zjc.demo.system.entity.SysApiLog;
import com.zjc.demo.system.entity.SysErrorLog;
import jakarta.annotation.Resource;
import javax.sql.DataSource;
import java.time.LocalDateTime;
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
 * 系统日志两表集成测试（Testcontainers 一次性库，Flyway 全量迁移建表，无 Docker 自动跳过）：
 * 聚焦 jsonb 列的写入与回读（{@code PgJsonbTypeHandler} 的真实链路）与审计字段自动填充。
 *
 * <p>
 * 用例数据统一用 {@code it-} 前缀隔离，每个用例前后做物理清理。
 *
 * @author jiancai.zhong
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("系统日志表集成（Testcontainers 一次性库）")
class SysLogMapperTest {

    /**
     * 一次性数据库容器，版本与生产 PostgreSQL 对齐；{@code @ServiceConnection} 自动装配数据源。
     */
    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");

    private static final String TRACE_PREFIX = "it-trace-";

    @Resource
    private SysApiLogMapper apiLogMapper;

    @Resource
    private SysErrorLogMapper errorLogMapper;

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
    @DisplayName("接口日志：jsonb 列写入 + 回读 roundtrip，审计字段自动填充")
    void apiLogJsonbRoundTrip() {
        SysApiLog log = new SysApiLog();
        log.setTraceId(TRACE_PREFIX + "api");
        log.setModule("system");
        log.setOperation("登录");
        log.setRequestUri("/api/sys/login");
        log.setRequestMethod("POST");
        log.setRequestQuery("a=1");
        log.setRequestHeaders("{\"authorization\":\"***\",\"user-agent\":\"it-agent\"}");
        log.setRequestBody("{\"username\":\"it-log-user\",\"password\":\"***\"}");
        log.setResponseBody("{\"code\":200}");
        log.setHttpStatus(200);
        log.setBizCode(200);
        log.setSuccess(true);
        log.setClientIp("127.0.0.1");
        log.setUserAgent("it-agent");
        log.setCostMs(12);
        log.setUserId(1L);
        log.setUsername("it-log-user");
        log.setRequestTime(LocalDateTime.now());

        assertThat(apiLogMapper.insert(log)).isEqualTo(1);
        assertThat(log.getId()).isNotNull();

        SysApiLog loaded = apiLogMapper.selectById(log.getId());
        assertThat(loaded).isNotNull();
        // jsonb 列回读为 JSON 文本，内容一致（键序由库端 jsonb 归一化，这里单键无歧义）
        assertThat(loaded.getRequestHeaders()).contains("it-agent").doesNotContain("Bearer");
        assertThat(loaded.getRequestBody()).contains("it-log-user").contains("***");
        assertThat(loaded.getResponseBody()).contains("\"code\": 200").contains("200");
        // 列类型必须是 jsonb，验证 TypeHandler 的 Types.OTHER 转译真的生效
        String columnType = jdbc.queryForObject(
                "SELECT data_type FROM information_schema.columns WHERE table_name = 'sys_api_log' "
                        + "AND column_name = 'request_headers'", String.class);
        assertThat(columnType).isEqualTo("jsonb");
        assertThat(loaded.getCreateTime()).isNotNull();
        assertThat(loaded.getUpdateTime()).isNotNull();
        assertThat(loaded.getDeleted()).isZero();
    }

    @Test
    @DisplayName("报错日志：jsonb 列写入 + 回读 roundtrip")
    void errorLogJsonbRoundTrip() {
        SysErrorLog log = new SysErrorLog();
        log.setTraceId(TRACE_PREFIX + "error");
        log.setModule("system");
        log.setOperation("登录");
        log.setRequestUri("/api/sys/login");
        log.setRequestMethod("POST");
        log.setClientIp("127.0.0.1");
        log.setErrorSource("SECURITY");
        log.setErrorType("com.zjc.demo.core.exception.BusinessException");
        log.setErrorCode(429);
        log.setHttpStatus(429);
        log.setErrorMessage("失败次数过多，账号已临时锁定");
        log.setStackTrace("com.zjc.demo.core.exception.BusinessException: 429\n\tat it.mock");
        log.setRequestParams("{\"query\":null,\"body\":[{\"username\":\"x\"}]}");
        log.setServerInfo("{\"host\":\"it-host\",\"thread\":\"http-nio\"}");
        log.setErrorTime(LocalDateTime.now());

        assertThat(errorLogMapper.insert(log)).isEqualTo(1);

        SysErrorLog loaded = errorLogMapper.selectById(log.getId());
        assertThat(loaded).isNotNull();
        assertThat(loaded.getErrorSource()).isEqualTo("SECURITY");
        // 切面落库的 body 是结构化节点（见 WebLogAspect.buildRequestParams），jsonb 归一化后可按键查询
        assertThat(loaded.getRequestParams()).contains("username").contains("\"x\"");
        assertThat(loaded.getServerInfo()).contains("it-host");
        assertThat(loaded.getCreateTime()).isNotNull();
    }

    /** 物理清理：本类写入的日志行均带 trace 前缀，按前缀删除 */
    private void cleanUp() {
        jdbc.update("DELETE FROM sys_api_log WHERE trace_id LIKE ?", TRACE_PREFIX + "%");
        jdbc.update("DELETE FROM sys_error_log WHERE trace_id LIKE ?", TRACE_PREFIX + "%");
    }
}
