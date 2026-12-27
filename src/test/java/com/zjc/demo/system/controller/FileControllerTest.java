package com.zjc.demo.system.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.zjc.demo.common.constant.system.UserStatus;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.service.LoginAttemptService;
import com.zjc.demo.system.service.SysUserRoleService;
import com.zjc.demo.system.service.SysUserService;
import java.util.List;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import com.zjc.demo.core.config.I18nConfig;
import com.zjc.demo.system.converter.SysLogConverterImpl;
import com.zjc.demo.system.converter.SysRoleConverterImpl;
import com.zjc.demo.system.converter.SysUserConverterImpl;
import com.zjc.demo.core.security.PasswordPolicy;
import com.zjc.demo.system.service.impl.AuthServiceImpl;
import com.zjc.demo.system.service.impl.SysUserImportExportServiceImpl;
import com.zjc.demo.system.schedule.ScheduleConfig;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * {@link FileController} 切片测试：上传成功 / 白名单 / 空文件与下载 404。
 *
 * <p>
 * 切片同时纳入 {@link SysUserController}（token 走真实登录接口换取）；
 * 上传目录指到 {@code target/test-uploads}（构建产物目录，随 clean 清理），测试不污染工作区。
 *
 * @author jiancai.zhong
 */
@Import({I18nConfig.class, SysLogConverterImpl.class, SysUserConverterImpl.class, SysRoleConverterImpl.class, AuthServiceImpl.class, SysUserImportExportServiceImpl.class, PasswordPolicy.class, ScheduleConfig.class})
@WebMvcTest(value = {FileController.class, SysUserController.class},
        properties = "app.file.upload-dir=target/test-uploads")
@DisplayName("FileController 接口切片")
class FileControllerTest {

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
     * 登录用户（id 固定 1）stub 成 admin，权限拦截器直通。
     */
    @BeforeEach
    void stubAdminRole() {
        given(sysUserRoleService.listRoleCodesByUserId(any())).willReturn(List.of("admin"));
    }

    @Test
    @DisplayName("上传：白名单类型 200，返回下载地址")
    void uploadSucceeds() throws Exception {
        String token = loginToken("uploader");
        MockMultipartFile file = new MockMultipartFile("file", "hello.txt", MediaType.TEXT_PLAIN_VALUE,
                "hello".getBytes());

        mockMvc.perform(multipart("/api/files").file(file).header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.storedName").value(Matchers.matchesPattern(
                        "[0-9a-f-]{36}\\.txt")))
                .andExpect(jsonPath("$.data.url").value(Matchers.matchesPattern(
                        "/api/files/\\d{6}/[0-9a-f-]{36}\\.txt")))
                .andExpect(jsonPath("$.data.size").value(5));
    }

    @Test
    @DisplayName("上传：扩展名不在白名单 → 400")
    void uploadRejectsExtension() throws Exception {
        String token = loginToken("uploader-2");
        MockMultipartFile file = new MockMultipartFile("file", "run.exe", MediaType.APPLICATION_OCTET_STREAM_VALUE,
                "MZ".getBytes());

        mockMvc.perform(multipart("/api/files").file(file).header("Authorization", token))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("上传：空文件 → 400")
    void uploadRejectsEmpty() throws Exception {
        String token = loginToken("uploader-3");
        MockMultipartFile file = new MockMultipartFile("file", "empty.txt", MediaType.TEXT_PLAIN_VALUE,
                new byte[0]);

        mockMvc.perform(multipart("/api/files").file(file).header("Authorization", token))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("请选择要上传的文件"));
    }

    @Test
    @DisplayName("下载：文件不存在 → 404")
    void downloadNotFound() throws Exception {
        String token = loginToken("downloader");
        mockMvc.perform(get("/api/files/202601/missing.txt").header("Authorization", token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(404));
    }

    /**
     * 走真实登录接口换取 token。
     *
     * @param username 登录名
     * @return 登录接口签发的 token 值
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

    private SysUser user() {
        SysUser user = new SysUser();
        user.setId(1L);
        user.setUsername("admin");
        user.setPassword("$2a$10$cipher");
        user.setStatus(UserStatus.ENABLED.getValue());
        return user;
    }
}
