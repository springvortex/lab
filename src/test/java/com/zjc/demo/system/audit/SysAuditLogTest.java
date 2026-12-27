package com.zjc.demo.system.audit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import jakarta.annotation.Resource;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * 操作审计全链路集成测试（Testcontainers 一次性库 + 真实登录 + 真库断言）：
 * 挂了 @AuditLog 的接口在真实请求链路里落审计行，覆盖三类核心场景——
 * update 的字段级 diff、create 的全量脱敏快照（phone 打码 / password 剔除）、
 * 403 安全失败记录（success=0）。审计落库是异步的，断言前轮询等待落库完成。
 *
 * @author jiancai.zhong
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
@DisplayName("操作审计全链路集成（Testcontainers 一次性库）")
class SysAuditLogTest {

    /**
     * 内置管理员主键（V20261226.1 迁移写入），也是被审计的对象之一。
     */
    private static final String ADMIN_ID = "2136027674121019395";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17.6");

    @Resource
    private MockMvc mockMvc;

    @Resource
    private DataSource dataSource;

    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        jdbc = new JdbcTemplate(dataSource);
        jdbc.update("DELETE FROM sys_audit_log");
    }

    @AfterEach
    void tearDown() {
        jdbc.update("DELETE FROM sys_user WHERE username LIKE 'audit-it-%'");
        jdbc.update("DELETE FROM sys_audit_log");
    }

    @Test
    @DisplayName("update：字段级 diff——before/after 只含变更字段（remark）")
    void updateRecordsFieldLevelDiff() throws Exception {
        String token = login("admin", "admin@2026");
        String targetId = createViaApi(token, "audit-it-target", "before-value", "13812345678");

        // 相同字段 + remark 变化：diff 应只有 remark 一对
        mockMvc.perform(put("/api/sys/users/" + targetId)
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"audit-it-target","phone":"13812345678","remark":"after-value"}
                                """))
                .andExpect(status().isOk());

        Map<String, Object> audit = awaitLatestAudit(targetId, "UPDATE");
        assertThat(audit.get("action")).isEqualTo("UPDATE");
        assertThat(audit.get("success")).isEqualTo(1);
        String beforeData = jsonAsString(audit.get("before_data"));
        String afterData = jsonAsString(audit.get("after_data"));
        // 字段级 diff：变更字段对齐出现（JSON 格式断言不绑定序列化器的空格风格）
        assertThat(beforeData).contains("remark").contains("before-value");
        assertThat(afterData).contains("remark").contains("after-value");
        // 未变更字段不进 diff（phone 保持原值）
        assertThat(beforeData).doesNotContain("phone");
        assertThat(afterData).doesNotContain("phone");
    }

    @Test
    @DisplayName("create：after 为全量脱敏快照——phone 打码、password 密文剔除")
    void createRecordsMaskedFullSnapshot() throws Exception {
        String token = login("admin", "admin@2026");
        String newUserId = createViaApi(token, "audit-it-created", null, "13812345678");

        Map<String, Object> audit = awaitLatestAudit(newUserId, "CREATE");
        assertThat(audit.get("action")).isEqualTo("CREATE");
        assertThat(audit.get("success")).isEqualTo(1);
        String beforeData = jsonAsString(audit.get("before_data"));
        String afterData = jsonAsString(audit.get("after_data"));
        // create：before 为 NULL，after 为全量
        assertThat(beforeData).isNull();
        assertThat(afterData).contains("audit-it-created");
        // 脱敏：手机号打码、password 整键剔除
        assertThat(afterData).contains("138****5678");
        assertThat(afterData).doesNotContain("13812345678");
        assertThat(afterData).doesNotContain("password");
    }

    @Test
    @DisplayName("403：无权限用户的管理操作记安全类失败（success=0）")
    void forbiddenAttemptIsRecorded() throws Exception {
        String adminToken = login("admin", "admin@2026");
        createViaApi(adminToken, "audit-it-noperm", null, null);

        String viewerToken = login("audit-it-noperm", "Admin@2026");
        mockMvc.perform(put("/api/sys/users/" + ADMIN_ID + "/status?status=0")
                        .header("Authorization", viewerToken))
                .andExpect(status().isForbidden());

        Map<String, Object> audit = awaitLatestAudit(ADMIN_ID, "UPDATE");
        assertThat(audit.get("action")).isEqualTo("UPDATE");
        assertThat(audit.get("success")).isEqualTo(0);
        assertThat((String) audit.get("error_message")).contains("sys:user:update");
        assertThat((String) audit.get("username")).isEqualTo("audit-it-noperm");
    }

    /**
     * 登录拿 token（真实密码链路）。
     *
     * @param username 登录名
     * @param password 明文密码
     * @return Authorization 头用的 token
     */
    private String login(String username, String password) throws Exception {
        String body = mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",\"password\":\"%s\"}".formatted(username, password)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.tokenValue");
    }

    /**
     * 通过接口创建用户（CREATE 审计的触发路径），返回新用户主键。
     *
     * @param token    管理员 token
     * @param username 登录名
     * @param remark   备注，可为 null
     * @param phone    手机号，可为 null
     * @return 新用户主键
     * @throws Exception 请求失败
     */
    private String createViaApi(String token, String username, String remark, String phone) throws Exception {
        String passwordField = "\"password\":\"Admin@2026\",";
        String remarkField = remark != null ? "\"remark\":\"%s\",".formatted(remark) : "";
        String phoneField = phone != null ? "\"phone\":\"%s\",".formatted(phone) : "";
        String body = mockMvc.perform(post("/api/sys/users")
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"%s\",%s%s%s\"status\":1}"
                                .formatted(username, passwordField, remarkField, phoneField)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        Object id = JsonPath.read(body, "$.data");
        return String.valueOf(id);
    }

    /**
     * jsonb 列经 JdbcTemplate 读出是 PGobject，统一转字符串。
     *
     * @param value 列值
     * @return JSON 字符串，NULL 列返回 null
     */
    private String jsonAsString(Object value) {
        if (value instanceof org.postgresql.util.PGobject pgObject) {
            return pgObject.getValue();
        }
        return value != null ? value.toString() : null;
    }

    /**
     * 轮询等待审计落库（异步 daemon 线程），最多 5 秒。
     *
     * @param objectId 操作对象主键
     * @return 最新一条审计记录
     * @throws InterruptedException 轮询被中断
     */
    private Map<String, Object> awaitLatestAudit(String objectId, String action) throws InterruptedException {
        for (int i = 0; i < 50; i++) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT * FROM sys_audit_log WHERE object_id = ? AND action = ? ORDER BY create_time DESC LIMIT 1",
                    objectId, action);
            if (!rows.isEmpty()) {
                return rows.get(0);
            }
            TimeUnit.MILLISECONDS.sleep(100);
        }
        throw new AssertionError("审计记录 5 秒内未落库: objectId=" + objectId);
    }
}
