package com.zjc.demo.system.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.zjc.demo.core.config.I18nConfig;
import com.zjc.demo.core.security.PasswordPolicy;
import com.zjc.demo.system.converter.SysMailTemplateConverterImpl;
import com.zjc.demo.system.converter.SysUserConverterImpl;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.service.LoginAttemptService;
import com.zjc.demo.system.service.SysUserRoleService;
import com.zjc.demo.system.service.SysUserService;
import com.zjc.demo.system.service.impl.AuthServiceImpl;
import com.zjc.demo.system.service.impl.SysUserImportExportServiceImpl;
import com.zjc.demo.system.schedule.ScheduleConfig;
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
 * {@link MailTemplateController} 切片测试：新增 / 详情 / 分页的核心分支。
 *
 * <p>
 * 切片同时纳入 {@link SysUserController}：token 走真实登录接口换取；
 * 模板 Service 是 {@code @MockitoBean}，Converter 用真实现验证白名单映射。
 *
 * @author jiancai.zhong
 */
@Import({I18nConfig.class, SysUserConverterImpl.class, SysMailTemplateConverterImpl.class,
        AuthServiceImpl.class, SysUserImportExportServiceImpl.class, PasswordPolicy.class,
        ScheduleConfig.class})
@WebMvcTest({MailTemplateController.class, SysUserController.class})
@DisplayName("MailTemplateController 接口切片")
class MailTemplateControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private com.zjc.demo.system.service.SysMailTemplateService mailTemplateService;

    @MockitoBean
    private SysUserService sysUserService;

    @MockitoBean
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private LoginAttemptService loginAttemptService;

    @MockitoBean
    private SysUserRoleService sysUserRoleService;

    /**
     * 登录用户 stub 成 admin：admin 跳过权限点比对。
     */
    @BeforeEach
    void stubAdminRole() {
        given(sysUserRoleService.listRoleCodesByUserId(any())).willReturn(List.of("admin"));
    }

    /**
     * 构造登录用户实体。
     *
     * @param id       主键
     * @param username 登录名
     * @return 用户实体
     */
    private SysUser user(Long id, String username) {
        SysUser user = new SysUser();
        user.setId(id);
        user.setUsername(username);
        user.setPassword("$2a$10$cipher");
        user.setStatus(1);
        return user;
    }

    /**
     * 走真实登录接口换 token（登录链路真跑 StpUtil）。
     *
     * @param username 登录名
     * @return token 值
     * @throws Exception MockMvc 调用异常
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

    @Test
    @DisplayName("新增模板：返回主键，params 由服务端序列化")
    void createReturnsId() throws Exception {
        given(mailTemplateService.createFrom(any())).willReturn(100L);

        mockMvc.perform(post("/api/sys/mail/templates")
                        .header("Authorization", loginToken("creator-mail"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"templateCode":"WELCOME","subject":"欢迎 ${username}",
                                 "content":"<p>你好</p>","contentType":1,
                                 "params":[{"name":"username","desc":"用户名","required":true}]}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(100));
    }

    @Test
    @DisplayName("模板代码非法（小写）：400，消息走 i18n")
    void invalidCodeIsRejected() throws Exception {
        mockMvc.perform(post("/api/sys/mail/templates")
                        .header("Authorization", loginToken("creator-mail-2"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"templateCode\":\"lower_case\",\"subject\":\"s\",\"content\":\"c\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    @Test
    @DisplayName("详情：返回白名单视图")
    void detailReturnsVo() throws Exception {
        com.zjc.demo.system.entity.SysMailTemplate template =
                new com.zjc.demo.system.entity.SysMailTemplate();
        template.setId(9L);
        template.setTemplateCode("WELCOME");
        template.setSubject("欢迎");
        template.setContent("<p>你好</p>");
        template.setContentType(1);
        template.setEnabled(1);
        given(mailTemplateService.requireById(9L)).willReturn(template);
        given(mailTemplateService.toVoWithParams(any())).willAnswer(invocation -> {
            com.zjc.demo.system.entity.SysMailTemplate source = invocation.getArgument(0);
            com.zjc.demo.system.dto.SysMailTemplateVo vo = new com.zjc.demo.system.dto.SysMailTemplateVo();
            vo.setId(source.getId());
            vo.setTemplateCode(source.getTemplateCode());
            vo.setSubject(source.getSubject());
            return vo;
        });

        mockMvc.perform(get("/api/sys/mail/templates/9")
                        .header("Authorization", loginToken("mail-detail")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.templateCode").value("WELCOME"));
    }

    @Test
    @DisplayName("详情不存在：404")
    void detailNotFound() throws Exception {
        given(mailTemplateService.requireById(999L))
                .willThrow(new com.zjc.demo.core.exception.BusinessException(
                        com.zjc.demo.common.constant.web.ApiResponseConstant.NOT_FOUND));

        mockMvc.perform(get("/api/sys/mail/templates/999")
                        .header("Authorization", loginToken("mail-404")))
                .andExpect(status().isNotFound());
    }
}
