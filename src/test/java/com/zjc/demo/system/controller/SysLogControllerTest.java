package com.zjc.demo.system.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jayway.jsonpath.JsonPath;
import com.zjc.demo.core.config.I18nConfig;
import com.zjc.demo.system.converter.SysLogConverterImpl;
import com.zjc.demo.system.converter.SysRoleConverterImpl;
import com.zjc.demo.system.converter.SysUserConverterImpl;
import com.zjc.demo.system.entity.SysApiLog;
import com.zjc.demo.system.entity.SysErrorLog;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.service.LoginAttemptService;
import com.zjc.demo.system.service.SysApiLogService;
import com.zjc.demo.system.service.SysAuditLogService;
import com.zjc.demo.system.service.SysErrorLogService;
import com.zjc.demo.system.service.SysUserRoleService;
import com.zjc.demo.system.service.SysUserService;
import com.zjc.demo.core.security.PasswordPolicy;
import com.zjc.demo.system.service.impl.AuthServiceImpl;
import com.zjc.demo.system.service.impl.SysUserImportExportServiceImpl;
import com.zjc.demo.system.schedule.ScheduleConfig;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * {@link SysLogController} 切片测试：分页 / 详情 / 权限的核心分支。
 *
 * <p>
 * 重点验证列表视图的大字段白名单——requestBody / stackTrace 等不进列表契约，
 * 原文只在详情视图出现。切片同时纳入 {@link SysUserController}：token 走真实
 * 登录接口换取（与 AuthControllerTest 同款），403 场景才有合法凭据可带。
 * 切面脱敏由入库方完成，切片不重复覆盖。
 *
 * @author jiancai.zhong
 */
@WebMvcTest({SysLogController.class, SysUserController.class})
@Import({I18nConfig.class, SysLogConverterImpl.class, SysUserConverterImpl.class,
        SysRoleConverterImpl.class, AuthServiceImpl.class, SysUserImportExportServiceImpl.class,
        PasswordPolicy.class, ScheduleConfig.class})
@DisplayName("SysLogController 接口切片")
class SysLogControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SysApiLogService sysApiLogService;

    @MockitoBean
    private SysErrorLogService sysErrorLogService;

    @MockitoBean
    private SysAuditLogService sysAuditLogService;

    @MockitoBean
    private SysUserRoleService sysUserRoleService;

    @MockitoBean
    private SysUserService sysUserService;

    @MockitoBean
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private LoginAttemptService loginAttemptService;

    /**
     * 默认 stub 成 admin：列表与详情直通权限比对。
     */
    @BeforeEach
    void stubAdminRole() {
        given(sysUserRoleService.listRoleCodesByUserId(any())).willReturn(List.of("admin"));
    }

    @Test
    @DisplayName("api 列表：返回白名单字段，大字段不在契约里")
    void apiPageExcludesBodyColumns() throws Exception {
        given(sysApiLogService.searchByCondition(any(), any(), any(), any(), any(), any(), any(), any()))
                .willReturn(oneApiLogPage());

        mockMvc.perform(get("/api/sys/logs/api").header("Authorization", loginToken("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].username").value("admin"))
                .andExpect(jsonPath("$.data.records[0].requestUri").value("/api/sys/users/1"))
                .andExpect(jsonPath("$.data.records[0].requestBody").doesNotExist())
                .andExpect(jsonPath("$.data.records[0].responseBody").doesNotExist())
                .andExpect(jsonPath("$.data.records[0].createTime").doesNotExist());
    }

    @Test
    @DisplayName("api 详情：包含脱敏后的请求头与出入参原文")
    void apiDetailIncludesBodyColumns() throws Exception {
        given(sysApiLogService.getById(1L)).willReturn(apiLog());

        mockMvc.perform(get("/api/sys/logs/api/1").header("Authorization", loginToken("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.traceId").value("trace-1"))
                .andExpect(jsonPath("$.data.requestBody").value("{\"username\":\"admin\"}"))
                .andExpect(jsonPath("$.data.requestHeaders").isNotEmpty());
    }

    @Test
    @DisplayName("api 详情：不存在 → 404")
    void apiDetailNotFound() throws Exception {
        given(sysApiLogService.getById(99L)).willReturn(null);

        mockMvc.perform(get("/api/sys/logs/api/99").header("Authorization", loginToken("admin")))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("error 列表：返回白名单字段，堆栈不在契约里")
    void errorPageExcludesStackTrace() throws Exception {
        given(sysErrorLogService.searchByCondition(any(), any(), any(), any(), any(), any(), any(), any()))
                .willReturn(oneErrorLogPage());

        mockMvc.perform(get("/api/sys/logs/error").header("Authorization", loginToken("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].errorSource").value("SOURCE_SECURITY"))
                .andExpect(jsonPath("$.data.records[0].errorMessage").value("无权限"))
                .andExpect(jsonPath("$.data.records[0].stackTrace").doesNotExist());
    }

    @Test
    @DisplayName("error 详情：包含堆栈与主机信息")
    void errorDetailIncludesStackTrace() throws Exception {
        given(sysErrorLogService.getById(2L)).willReturn(errorLog());

        mockMvc.perform(get("/api/sys/logs/error/2").header("Authorization", loginToken("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.traceId").value("trace-2"))
                .andExpect(jsonPath("$.data.stackTrace").isNotEmpty())
                .andExpect(jsonPath("$.data.serverInfo").isNotEmpty());
    }

    @Test
    @DisplayName("api 列表：角色无 sys:log:query 权限点 → 403")
    void apiPageWithoutPermission() throws Exception {
        given(sysUserRoleService.listRoleCodesByUserId(any())).willReturn(List.of("viewer"));

        mockMvc.perform(get("/api/sys/logs/api").header("Authorization", loginToken("viewer")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message")
                        .value("无权限执行该操作，需要权限点「sys:log:query」"));
    }

    @Test
    @DisplayName("api 列表：未携带 token → 401")
    void apiPageRequiresToken() throws Exception {
        mockMvc.perform(get("/api/sys/logs/api"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    /**
     * 走真实登录接口换取 token（登录链路依赖的 Service 均已 mock）。
     *
     * @param username 登录名
     * @return 登录接口签发的 token 值
     */
    private String loginToken(String username) throws Exception {
        given(sysUserService.getByUsername(username)).willReturn(user(username));
        given(passwordEncoder.matches("plain", "$2a$10$cipher")).willReturn(true);
        given(sysUserService.updateById(any())).willReturn(true);
        String body = mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"plain\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.tokenValue");
    }

    private SysUser user(String username) {
        SysUser entity = new SysUser();
        entity.setId(1L);
        entity.setUsername(username);
        entity.setPassword("$2a$10$cipher");
        entity.setStatus(com.zjc.demo.common.constant.system.UserStatus.ENABLED.getValue());
        return entity;
    }

    private Page<SysApiLog> oneApiLogPage() {
        Page<SysApiLog> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(apiLog()));
        return page;
    }

    private Page<SysErrorLog> oneErrorLogPage() {
        Page<SysErrorLog> page = new Page<>(1, 10, 1);
        page.setRecords(List.of(errorLog()));
        return page;
    }

    private SysApiLog apiLog() {
        SysApiLog entity = new SysApiLog();
        entity.setTraceId("trace-1");
        entity.setModule("system");
        entity.setOperation("查询用户详情");
        entity.setRequestUri("/api/sys/users/1");
        entity.setRequestMethod("GET");
        entity.setRequestHeaders("{\"Authorization\":\"***\"}");
        entity.setRequestBody("{\"username\":\"admin\"}");
        entity.setResponseBody("{\"code\":200}");
        entity.setHttpStatus(200);
        entity.setSuccess(true);
        entity.setUsername("admin");
        entity.setUserId(1L);
        entity.setRequestTime(LocalDateTime.of(2026, 12, 27, 10, 0));
        return entity;
    }

    private SysErrorLog errorLog() {
        SysErrorLog entity = new SysErrorLog();
        entity.setTraceId("trace-2");
        entity.setModule("system");
        entity.setOperation("踢人下线");
        entity.setRequestUri("/api/sys/users/2/kick");
        entity.setRequestMethod("POST");
        entity.setErrorSource("SOURCE_SECURITY");
        entity.setErrorType("com.zjc.demo.core.exception.BusinessException");
        entity.setErrorCode(403);
        entity.setHttpStatus(403);
        entity.setErrorMessage("无权限");
        entity.setStackTrace("java.lang.RuntimeException: 无权限\n\tat ...");
        entity.setServerInfo("{\"host\":\"localhost\",\"thread\":\"http-nio-8000-exec-1\"}");
        entity.setUsername("admin");
        entity.setUserId(1L);
        entity.setErrorTime(LocalDateTime.of(2026, 12, 27, 10, 1));
        return entity;
    }
}
