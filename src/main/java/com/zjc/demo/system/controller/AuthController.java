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
 * 认证相关接口：当前用户信息、登出、token 换发。
 *
 * <p>
 * 鉴权为 Sa-Token JWT Mixin 模式（见 SaTokenAuthConfig）：token 是 JWT（携带身份），
 * 会话与 token 状态存 Redis。登出即删除当前会话，token 立即失效；换发采用
 * 「注销旧会话 + 重签全新 JWT」——携带有效 token 调 {@code /api/sys/renew}，
 * 旧 token 立即作废，前端在过期前滑动调用即可保持登录态；管理员可按账号踢下线
 * （见 SysUserController 的 kick 接口）。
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
     * 登出：Mixin 模式下服务端删除当前 token 的 Redis 会话，token 立即失效。
     *
     * @return 固定成功提示
     */
    @PostMapping("/api/sys/logout")
    @Operation(summary = "登出")
    public ApiResponse<Void> logout() {
        StpUtil.logout();
        return ApiResponse.successMessage("已登出");
    }

    /**
     * token 换发：先注销当前会话再签发全新 JWT，旧 token 立即失效，有效期重新起算。
     *
     * <p>
     * username 从当前登录态原样搬进新 token，接口日志的 username 冗余列不受影响。
     *
     * @return 新登录态：token 请求头名与全新 token 值
     */
    @PostMapping("/api/sys/renew")
    @Operation(summary = "token 换发（旧 token 作废重签）")
    public ApiResponse<LoginVo> renew() {
        Long userId = CurrentUser.id();
        String username = CurrentUser.username();
        // 先删当前会话再重登：is-share=false 下旧 token 立即失效，换发即真正的续期
        StpUtil.logout();
        StpUtil.login(userId, new SaLoginParameter().setExtra(SaTokenAuthConfig.USERNAME_EXTRA, username));
        SaTokenInfo tokenInfo = StpUtil.getTokenInfo();
        return ApiResponse.success(new LoginVo(tokenInfo.getTokenName(), tokenInfo.getTokenValue(), userId));
    }
}
