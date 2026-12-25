package com.zjc.demo.system.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zjc.demo.common.constant.system.UserStatus;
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
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 系统日志两表集成测试（Testcontainers 一次性库，Flyway 全量迁移建表，无 Docker 自动跳过）：
 * 覆盖 jsonb 列的写入与回读（{@code PgJsonbTypeHandler} 的真实链路）、
 * 以及 401 / 403 触发日志落库的完整链路（切面事件 → 异步写入器 → 落库）。
 *
 * <p>
 * 用例数据统一用 {@code it-} 前缀隔离，每个用例前后做物理清理。
 *
 * @author jiancai.zhong
 */
@SpringBootTest
@AutoConfigureMockMvc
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
    private static final String USERNAME_PREFIX = "it-log-user-";

    /** 异步落库的最长等待：消费线程 poll 最长 1 秒取到首个任务，留一倍余量 */
    private static final long ASYNC_WAIT_MS = 2000;

    @Resource
    private SysApiLogMapper apiLogMapper;

    @Resource
    private SysErrorLogMapper errorLogMapper;

    @Resource
    private PasswordEncoder passwordEncoder;

    @Resource
    private DataSource dataSource;

    @Resource
    private MockMvc mockMvc;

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

    @Test
    @DisplayName("401 链路：拦截器拒绝 → 补发访问事件 → 异步落库 api_log，且不落 error_log")
    void loginRejected401Recorded() throws Exception {
        mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + USERNAME_PREFIX + "ghost\",\"password\":\"whatever\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));

        Thread.sleep(ASYNC_WAIT_MS);

        Integer apiCount = jdbc.queryForObject(
                "SELECT count(*) FROM sys_api_log WHERE request_uri = '/api/sys/login' AND http_status = 401",
                Integer.class);
        assertThat(apiCount).isGreaterThanOrEqualTo(1);
        // 401 按记录规则不进 error_log
        Integer errorCount = jdbc.queryForObject(
                "SELECT count(*) FROM sys_error_log WHERE http_status = 401", Integer.class);
        assertThat(errorCount).isZero();
    }

    @Test
    @DisplayName("403 链路：禁用账号登录 → SECURITY 报错事件 → 异步落库 error_log")
    void loginDisabled403Recorded() throws Exception {
        // 真实插入一个禁用状态的 it- 用户（密码 BCrypt 密文落库），登录走完密码校验后被状态检查拒绝；
        // sys_user 主键是应用侧雪花号，不依赖数据库序列，直接用固定大数避开冲突
        String username = USERNAME_PREFIX + "disabled";
        String encoded = passwordEncoder.encode("it-pwd");
        jdbc.update("INSERT INTO sys_user (id, username, password, status, deleted, create_time) "
                        + "VALUES (?, ?, ?, ?, 0, now())",
                900000000001L, username, encoded, UserStatus.DISABLED.getValue());

        mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"it-pwd\"}"))
                .andExpect(status().isForbidden());

        Thread.sleep(ASYNC_WAIT_MS);

        Integer securityCount = jdbc.queryForObject(
                "SELECT count(*) FROM sys_error_log WHERE error_source = 'SECURITY' AND http_status = 403 "
                        + "AND request_uri = '/api/sys/login'", Integer.class);
        assertThat(securityCount).isGreaterThanOrEqualTo(1);
    }

    /** 物理清理：日志行按 trace 前缀，业务用户按用户名前缀 */
    private void cleanUp() {
        jdbc.update("DELETE FROM sys_api_log WHERE trace_id LIKE ? OR request_uri = '/api/sys/login'",
                TRACE_PREFIX + "%");
        jdbc.update("DELETE FROM sys_error_log WHERE trace_id LIKE ? OR request_uri = '/api/sys/login'",
                TRACE_PREFIX + "%");
        jdbc.update("DELETE FROM sys_user WHERE username LIKE ?", USERNAME_PREFIX + "%");
    }
}
