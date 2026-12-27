package com.zjc.demo.system.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jayway.jsonpath.JsonPath;
import com.zjc.demo.common.constant.system.UserStatus;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.service.LoginAttemptService;
import com.zjc.demo.system.service.SysUserRoleService;
import com.zjc.demo.system.service.SysUserService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.zjc.demo.core.config.I18nConfig;
import com.zjc.demo.system.converter.SysLogConverterImpl;
import com.zjc.demo.core.security.PasswordPolicy;
import com.zjc.demo.system.service.impl.AuthServiceImpl;
import com.zjc.demo.system.service.impl.SysUserImportExportServiceImpl;
import com.zjc.demo.system.schedule.ScheduleConfig;
import com.zjc.demo.system.converter.SysRoleConverterImpl;
import com.zjc.demo.system.converter.SysUserConverterImpl;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * {@link SysUserController} 切片测试，顺带验证 {@code GlobalExceptionHandler} 与
 * 权限拦截器的关键分支。Service 全部 mock，不碰数据库。
 *
 * @author jiancai.zhong
 */
@Import({I18nConfig.class, SysLogConverterImpl.class, SysUserConverterImpl.class, SysRoleConverterImpl.class, AuthServiceImpl.class, SysUserImportExportServiceImpl.class, PasswordPolicy.class, ScheduleConfig.class})
@WebMvcTest(SysUserController.class)
@DisplayName("SysUserController 接口切片")
class SysUserControllerTest {

    @Autowired
    private MockMvc mockMvc;

    /** Boot 4 移除了 @MockBean，用 Spring 自带的 @MockitoBean 替代 */
    @MockitoBean
    private SysUserService sysUserService;

    /** 密码加密器在独立 Config 里，切片测试不装配，mock 掉 */
    @MockitoBean
    private PasswordEncoder passwordEncoder;

    /** 失败锁定服务按登录名记在内存里，切片测试不装配，mock 掉 */
    @MockitoBean
    private LoginAttemptService loginAttemptService;

    /**
     * 用户角色绑定服务：RbacConfig 装配的 PermissionInterceptor 会用它查角色码。
     * 默认把登录用户（id 固定 1）stub 成 admin，走「直通」分支；
     * 验证权限不足的用例单独覆盖 stub。
     */
    @MockitoBean
    private SysUserRoleService sysUserRoleService;

    /**
     * 权限默认放行：切片里登录用户的 id 固定是 1（见 user()），stub 成 admin 后全部接口可访问。
     */
    @BeforeEach
    void stubAdminRole() {
        given(sysUserRoleService.listRoleCodesByUserId(any())).willReturn(List.of("admin"));
    }

    @Test
    @DisplayName("详情：200 且不回传密码")
    void detailStripsPassword() throws Exception {
        given(sysUserService.getById(1L)).willReturn(user(1L, "admin"));

        mockMvc.perform(get("/api/sys/users/1").header("Authorization", loginToken("admin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.username").value("admin"))
                .andExpect(jsonPath("$.data.password").doesNotExist());
    }

    @Test
    @DisplayName("详情：角色无权限点 → 403，安全日志口径")
    void detailWithoutPermission() throws Exception {
        given(sysUserRoleService.listRoleCodesByUserId(any())).willReturn(List.of("viewer"));
        given(sysUserService.getById(1L)).willReturn(user(1L, "admin"));

        mockMvc.perform(get("/api/sys/users/1").header("Authorization", loginToken("admin")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403))
                .andExpect(jsonPath("$.message").value("无权限执行该操作，需要权限点「sys:user:query」"));
    }

    @Test
    @DisplayName("详情：不存在走 BusinessException → 404")
    void detailNotFound() throws Exception {
        given(sysUserService.getById(999L)).willReturn(null);

        mockMvc.perform(get("/api/sys/users/999").header("Authorization", loginToken("admin-404")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404))
                .andExpect(jsonPath("$.message").value("资源不存在"));
    }

    @Test
    @DisplayName("新增：@NotBlank 失败 → 400，提示到具体字段")
    void createParamInvalid() throws Exception {
        mockMvc.perform(post("/api/sys/users")
                        .header("Authorization", loginToken("creator"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.message").value("username: 登录名不能为空"));
    }

    @Test
    @DisplayName("新增：密码为空 → 400")
    void createPasswordRequired() throws Exception {
        mockMvc.perform(post("/api/sys/users")
                        .header("Authorization", loginToken("creator-2"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"someone\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("密码不能为空"));
    }

    @Test
    @DisplayName("分页：返回 PageResult 结构，密码剥空")
    void pageReturnsPageResult() throws Exception {
        Page<SysUser> page = new Page<>(1, 10);
        page.setTotal(1);
        page.setRecords(List.of(user(1L, "admin")));
        given(sysUserService.searchByCondition(any(), any(), any(), any())).willReturn(page);

        mockMvc.perform(get("/api/sys/users")
                        .header("Authorization", loginToken("pager"))
                        .param("current", "1").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].username").value("admin"))
                .andExpect(jsonPath("$.data.records[0].password").doesNotExist());
    }

    @Test
    @DisplayName("受保护接口：未携带 token → 401")
    void protectedEndpointRequiresToken() throws Exception {
        mockMvc.perform(get("/api/sys/users/1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("未提供访问令牌，请先登录"));
    }

    @Test
    @DisplayName("登录：密码正确 → 200，签发 JWT 登录态")
    void loginSuccess() throws Exception {
        given(sysUserService.getByUsername("admin")).willReturn(user(1L, "admin"));
        given(passwordEncoder.matches("plain", "$2a$10$cipher")).willReturn(true);
        given(sysUserService.updateById(any())).willReturn(true);

        mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"plain\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.tokenName").value("Authorization"))
                .andExpect(jsonPath("$.data.tokenValue").isNotEmpty())
                .andExpect(jsonPath("$.data.userId").value(1));
    }

    @Test
    @DisplayName("登录：密码错误 → 401，文案不区分账号是否存在")
    void loginWrongPassword() throws Exception {
        given(sysUserService.getByUsername("admin")).willReturn(user(1L, "admin"));
        given(passwordEncoder.matches("bad", "$2a$10$cipher")).willReturn(false);

        mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"bad\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401))
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test
    @DisplayName("登录：用户不存在 → 401，同一文案防枚举")
    void loginUserNotFound() throws Exception {
        given(sysUserService.getByUsername("ghost")).willReturn(null);

        mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"ghost\",\"password\":\"whatever\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("用户名或密码错误"));
    }

    @Test
    @DisplayName("登录：用户名被锁 → 429")
    void loginLocked() throws Exception {
        given(loginAttemptService.isLocked("admin")).willReturn(true);

        mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"plain\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value(429));
    }

    @Test
    @DisplayName("登录：账号被禁用 → 403")
    void loginDisabled() throws Exception {
        SysUser disabled = user(1L, "admin");
        disabled.setStatus(UserStatus.DISABLED.getValue());
        given(sysUserService.getByUsername("admin")).willReturn(disabled);
        given(passwordEncoder.matches("plain", "$2a$10$cipher")).willReturn(true);

        mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin\",\"password\":\"plain\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(403));
    }

    /**
     * 走真实登录接口换取 token：受保护接口的用例用它拿登录态，顺带覆盖「登录签发 + 拦截器校验」链路。
     *
     * @param username 登录名，mock 的用户登录名与之相同
     * @return 登录接口签发的 token 值
     */
    private String loginToken(String username) throws Exception {
        given(sysUserService.getByUsername(username)).willReturn(user(1L, username));
        given(passwordEncoder.matches("plain", "$2a$10$cipher")).willReturn(true);
        given(sysUserService.updateById(any())).willReturn(true);

        String body = mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"plain\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tokenValue").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.tokenValue");
    }

    private SysUser user(long id, String username) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setUsername(username);
        user.setPassword("$2a$10$cipher");
        user.setStatus(UserStatus.ENABLED.getValue());
        return user;
    }
}
