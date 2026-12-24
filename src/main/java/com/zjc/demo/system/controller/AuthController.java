package com.zjc.demo.system.controller;

import cn.dev33.satoken.stp.SaTokenInfo;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.zjc.demo.common.constant.system.RolePermission;
import com.zjc.demo.common.web.ApiResponse;
import com.zjc.demo.core.config.SaTokenAuthConfig;
import com.zjc.demo.core.security.CurrentUser;
import com.zjc.demo.system.dto.LoginVo;
import com.zjc.demo.system.dto.MeVo;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.service.SysUserService;
import com.zjc.demo.system.service.SysUserRoleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证相关接口：当前用户信息、登出、无状态续期。
 *
 * <p>
 * 无状态 JWT 的能力边界（见 SaTokenAuthConfig）：服务端不存会话，无法强制作废旧 token、
 * 无法服务端续期。登出由前端丢弃 token 完成（本接口存在只为调用语义完整）；
 * 续期采用「换发」——携带旧 token 调 {@code /api/sys/renew}，校验通过后签发全新 JWT，
 * 前端在过期前滑动调用即可保持登录态（旧 token 在剩余有效期内依然可用，属无状态模式的固有边界）。
 *
 * @author jiancai.zhong
 */
@RestController
@Tag(name = "认证", description = "当前用户信息 / 登出 / token 换发")
public class AuthController {

    @Resource
    private SysUserService sysUserService;

    @Resource
    private SysUserRoleService sysUserRoleService;

    /**
     * 当前用户信息：主键、登录名、昵称、角色码与权限点合集。
     *
     * <p>
     * 权限点由角色码经 {@link RolePermission#permissionsOf} 映射合并去重；
     * 持有 {@code admin} 角色返回 {@code *}。前端可据此做按钮级显隐。
     *
     * @return 当前用户信息
     */
    @GetMapping("/api/sys/me")
    @Operation(summary = "当前用户信息")
    public ApiResponse<MeVo> me() {
        Long userId = CurrentUser.id();
        SysUser user = sysUserService.getById(userId);
        List<String> roles = sysUserRoleService.listRoleCodesByUserId(userId);

        Set<String> permissions = new LinkedHashSet<>();
        for (String role : roles) {
            permissions.addAll(RolePermission.permissionsOf(role));
        }
        return ApiResponse.success(new MeVo(userId, CurrentUser.username(),
                user != null ? user.getNickname() : null, roles, List.copyOf(permissions)));
    }

    /**
     * 登出：无状态模式下服务端没有会话可删，旧 token 在剩余有效期内仍可用，
     * 真正作废需前端丢弃 token（或 fork 切到 Redis 会话模式）。
     *
     * @return 固定成功提示
     */
    @PostMapping("/api/sys/logout")
    @Operation(summary = "登出")
    public ApiResponse<Void> logout() {
        // 无状态 JWT：logout 无服务端可回收的会话，调用它保持接口语义完整，见类注释
        StpUtil.logout();
        return ApiResponse.successMessage("已登出，请丢弃本地 token");
    }

    /**
     * token 换发（无状态续期）：校验当前 token 有效后签发全新 JWT，有效期重新起算。
     *
     * <p>
     * username 从旧 token extra 原样搬进新 token，接口日志的 username 冗余列不受影响。
     *
     * @return 新登录态：token 请求头名与全新 token 值
     */
    @PostMapping("/api/sys/renew")
    @Operation(summary = "token 换发（无状态续期）")
    public ApiResponse<LoginVo> renew() {
        Long userId = CurrentUser.id();
        String username = CurrentUser.username();
        StpUtil.login(userId, new SaLoginParameter().setExtra(SaTokenAuthConfig.USERNAME_EXTRA, username));
        SaTokenInfo tokenInfo = StpUtil.getTokenInfo();
        return ApiResponse.success(new LoginVo(tokenInfo.getTokenName(), tokenInfo.getTokenValue(), userId));
    }
}
