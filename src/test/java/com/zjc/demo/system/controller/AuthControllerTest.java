package com.zjc.demo.system.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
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
 * {@link AuthController} 切片测试：me / logout / renew 三个接口的核心分支。
 *
 * <p>
 * 切片同时纳入 {@link SysUserController}：token 走真实登录接口换取，
 * 顺带覆盖「登录签发 + renew 换发」的无状态 JWT 链路。
 *
 * @author jiancai.zhong
 */
@Import({I18nConfig.class, SysLogConverterImpl.class, SysUserConverterImpl.class, SysRoleConverterImpl.class, AuthServiceImpl.class, SysUserImportExportServiceImpl.class, PasswordPolicy.class, ScheduleConfig.class})
@WebMvcTest({AuthController.class, SysUserController.class})
@DisplayName("AuthController 接口切片")
class AuthControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SysUserService sysUserService;

    @MockitoBean
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private LoginAttemptService loginAttemptService;

    @MockitoBean
    private SysUserRoleService sysUserRoleService;

    /**
     * 登录用户（id 固定 1）stub 成 admin：me 的权限点合集应为「*」。
     */
    @BeforeEach
    void stubAdminRole() {
        given(sysUserRoleService.listRoleCodesByUserId(any())).willReturn(List.of("admin"));
    }

    @Test
    @DisplayName("me：返回主键、用户名、角色码与权限点合集「*」")
    void meReturnsRolesAndPermissions() throws Exception {
        given(sysUserService.getByUsername("me-user")).willReturn(user("me-user"));
        given(passwordEncoder.matches("plain", "$2a$10$cipher")).willReturn(true);
        given(sysUserService.updateById(any())).willReturn(true);
        given(sysUserService.getById(1L)).willReturn(user("me-user"));

        String token = loginToken("me-user");
        mockMvc.perform(get("/api/sys/me").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.username").value("me-user"))
                .andExpect(jsonPath("$.data.roles[0]").value("admin"))
                .andExpect(jsonPath("$.data.permissions[0]").value("*"));
    }

    @Test
    @DisplayName("renew：携带有效 token 换发新 JWT")
    void renewIssuesNewToken() throws Exception {
        given(sysUserService.getByUsername("renew-user")).willReturn(user("renew-user"));
        given(passwordEncoder.matches("plain", "$2a$10$cipher")).willReturn(true);
        given(sysUserService.updateById(any())).willReturn(true);

        String token = loginToken("renew-user");
        mockMvc.perform(post("/api/sys/renew").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.tokenName").value("Authorization"))
                .andExpect(jsonPath("$.data.tokenValue").isNotEmpty())
                .andExpect(jsonPath("$.data.userId").value(1));
    }

    @Test
    @DisplayName("logout：删除 Redis 会话返回成功提示")
    void logoutSucceeds() throws Exception {
        given(sysUserService.getByUsername("bye-user")).willReturn(user("bye-user"));
        given(passwordEncoder.matches("plain", "$2a$10$cipher")).willReturn(true);
        given(sysUserService.updateById(any())).willReturn(true);

        String token = loginToken("bye-user");
        mockMvc.perform(post("/api/sys/logout").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.message").value("已登出"));
    }

    @Test
    @DisplayName("me：未携带 token → 401")
    void meRequiresToken() throws Exception {
        mockMvc.perform(get("/api/sys/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    @DisplayName("i18n：Accept-Language en-US 登录失败返回英文文案")
    void loginFailsWithEnglishLocale() throws Exception {
        given(sysUserService.getByUsername("en-user")).willReturn(user("en-user"));
        given(passwordEncoder.matches("wrong", "$2a$10$cipher")).willReturn(false);

        mockMvc.perform(post("/api/sys/login")
                        .header("Accept-Language", "en-US")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"en-user\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Incorrect username or password"));
    }

    @Test
    @DisplayName("i18n：Accept-Language en-US 校验消息返回英文（validator Locale 跟随）")
    void validationFailsWithEnglishLocale() throws Exception {
        mockMvc.perform(post("/api/sys/login")
                        .header("Accept-Language", "en-US")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"\",\"password\":\"plain\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("username: Username is required"));
    }

    @Test
    @DisplayName("i18n：Accept-Language zh-HK 登录失败返回港繁文案")
    void loginFailsWithHongKongLocale() throws Exception {
        given(sysUserService.getByUsername("hk-user")).willReturn(user("hk-user"));
        given(passwordEncoder.matches("wrong", "$2a$10$cipher")).willReturn(false);

        mockMvc.perform(post("/api/sys/login")
                        .header("Accept-Language", "zh-HK")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"hk-user\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("用戶名稱或密碼錯誤"));
    }

    /**
     * 走真实登录接口换取 token。
     *
     * @param username 登录名
     * @return 登录接口签发的 token 值
     */
    private String loginToken(String username) throws Exception {
        String body = mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"plain\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.tokenValue");
    }

    private SysUser user(String username) {
        SysUser user = new SysUser();
        user.setId(1L);
        user.setUsername(username);
        user.setPassword("$2a$10$cipher");
        user.setStatus(com.zjc.demo.common.constant.system.UserStatus.ENABLED.getValue());
        return user;
    }
}
