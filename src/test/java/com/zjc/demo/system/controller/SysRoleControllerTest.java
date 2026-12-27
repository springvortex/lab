package com.zjc.demo.system.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.zjc.demo.system.entity.SysRole;
import com.zjc.demo.system.service.LoginAttemptService;
import com.zjc.demo.system.service.SysRoleService;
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
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * {@link SysRoleController} 切片测试：角色创建冲突、分配校验与用户角色查询。
 *
 * @author jiancai.zhong
 */
@Import({I18nConfig.class, SysLogConverterImpl.class, SysUserConverterImpl.class, SysRoleConverterImpl.class, AuthServiceImpl.class, SysUserImportExportServiceImpl.class, PasswordPolicy.class, ScheduleConfig.class})
@WebMvcTest({SysRoleController.class, SysUserController.class})
@DisplayName("SysRoleController 接口切片")
class SysRoleControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SysRoleService sysRoleService;

    @MockitoBean
    private SysUserRoleService sysUserRoleService;

    @MockitoBean
    private SysUserService sysUserService;

    @MockitoBean
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private LoginAttemptService loginAttemptService;

    /**
     * 登录用户（id 固定 1）stub 成 admin，权限拦截器直通。
     */
    @BeforeEach
    void stubAdminRole() {
        given(sysUserRoleService.listRoleCodesByUserId(any())).willReturn(List.of("admin"));
    }

    @Test
    @DisplayName("新建角色：200 返回主键")
    void createReturnsId() throws Exception {
        willAnswer(invocation -> {
            invocation.getArgument(0, SysRole.class).setId(99L);
            return true;
        }).given(sysRoleService).save(any(SysRole.class));

        String token = loginToken("creator");
        mockMvc.perform(post("/api/sys/roles").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"auditor\",\"name\":\"审计员\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(99));
    }

    @Test
    @DisplayName("新建角色：角色码已存在 → 409")
    void createDuplicateCode() throws Exception {
        given(sysRoleService.save(any(SysRole.class))).willThrow(new DuplicateKeyException("dup"));

        String token = loginToken("creator-2");
        mockMvc.perform(post("/api/sys/roles").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"admin\",\"name\":\"重复角色\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("角色码「admin」已存在"));
    }

    @Test
    @DisplayName("新建角色：角色码格式非法 → 400")
    void createInvalidCode() throws Exception {
        String token = loginToken("creator-3");
        mockMvc.perform(post("/api/sys/roles").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"code\":\"Bad_Code\",\"name\":\"非法角色\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("code: 角色码只能包含小写字母、数字与连字符"));
    }

    @Test
    @DisplayName("分配角色：存在无效角色 ID → 400")
    void assignWithInvalidRole() throws Exception {
        given(sysRoleService.listByIds(any())).willReturn(List.of());

        String token = loginToken("assigner");
        mockMvc.perform(put("/api/sys/users/1/roles").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[888]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("存在无效的角色 ID"));
    }

    @Test
    @DisplayName("查询用户角色码：返回绑定列表")
    void userRolesReturnsCodes() throws Exception {
        given(sysUserRoleService.listRoleCodesByUserId(1L)).willReturn(List.of("admin"));

        String token = loginToken("viewer");
        mockMvc.perform(get("/api/sys/users/1/roles").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0]").value("admin"));
    }

    /**
     * 走真实登录接口换取 token（登录接口在随切片装配的 SysUserController 里）。
     *
     * @param username 登录名
     * @return token 值
     */
    private String loginToken(String username) throws Exception {
        given(sysUserService.getByUsername(username)).willReturn(user());
        given(passwordEncoder.matches("plain", "$2a$10$cipher")).willReturn(true);
        given(sysUserService.updateById(any())).willReturn(true);

        String body = mockMvc.perform(post("/api/sys/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + username + "\",\"password\":\"plain\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.tokenValue");
    }

    private com.zjc.demo.system.entity.SysUser user() {
        com.zjc.demo.system.entity.SysUser user = new com.zjc.demo.system.entity.SysUser();
        user.setId(1L);
        user.setUsername("admin");
        user.setPassword("$2a$10$cipher");
        user.setStatus(com.zjc.demo.common.constant.system.UserStatus.ENABLED.getValue());
        return user;
    }
}
