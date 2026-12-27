package com.zjc.demo.system.service.impl;

import cn.dev33.satoken.stp.SaTokenInfo;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import com.zjc.demo.common.constant.system.UserStatus;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.core.config.SaTokenAuthConfig;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.system.dto.LoginDto;
import com.zjc.demo.system.dto.LoginVo;
import com.zjc.demo.system.entity.SysUser;
import com.zjc.demo.system.service.AuthService;
import com.zjc.demo.system.service.LoginAttemptService;
import com.zjc.demo.system.service.SysUserService;
import java.time.LocalDateTime;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

/**
 * 登录业务服务实现。流程与口径见 {@link AuthService}；
 * 登录失败同时记用户名与 IP 两个维度的计数（recordLoginFailure）。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Service
public class AuthServiceImpl implements AuthService {

    /**
     * 用户不存在时用于抹平时序差异的假 BCrypt 密文，不对应任何真实密码。
     */
    private static final String DUMMY_PASSWORD_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final LoginAttemptService loginAttemptService;

    private final SysUserService sysUserService;

    private final PasswordEncoder passwordEncoder;

    public AuthServiceImpl(LoginAttemptService loginAttemptService,
            SysUserService sysUserService, PasswordEncoder passwordEncoder) {
        this.loginAttemptService = loginAttemptService;
        this.sysUserService = sysUserService;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * 登录主流程：限流与锁定检查 → 密码匹配（时序抹平）→ 状态校验 →
     * 刷新登录信息 → 签发 Mixin 模式登录态（username 写进 JWT extra，
     * 接口日志的 username 冗余列从 token 解析，落库不用查库）。
     *
     * @param loginDto 登录入参
     * @param clientIp 客户端 IP
     * @return 登录态
     */
    @Override
    public LoginVo login(LoginDto loginDto, String clientIp) {
        String username = loginDto.getUsername();
        if (loginAttemptService.isIpThrottled(clientIp)) {
            throw new BusinessException(ApiResponseConstant.TOO_MANY_REQUESTS.code(), "请求过于频繁，请稍后再试", "error.429");
        }
        if (loginAttemptService.isLocked(username)) {
            throw new BusinessException(ApiResponseConstant.TOO_MANY_REQUESTS.code(),
                    "失败次数过多，账号已临时锁定，请稍后再试", "error.login.locked");
        }

        SysUser user = sysUserService.getByUsername(username);
        if (user == null) {
            passwordEncoder.matches(loginDto.getPassword(), DUMMY_PASSWORD_HASH);
            recordLoginFailure(username, clientIp);
            throw new BusinessException(ApiResponseConstant.UNAUTHORIZED.code(), "用户名或密码错误", "error.login.failed");
        }
        if (!passwordEncoder.matches(loginDto.getPassword(), user.getPassword())) {
            recordLoginFailure(username, clientIp);
            throw new BusinessException(ApiResponseConstant.UNAUTHORIZED.code(), "用户名或密码错误", "error.login.failed");
        }
        if (!Integer.valueOf(UserStatus.ENABLED.getValue()).equals(user.getStatus())) {
            throw new BusinessException(ApiResponseConstant.FORBIDDEN.code(), "账号已被禁用或锁定", "error.login.disabled");
        }

        loginAttemptService.clear(username);
        user.setLastLoginTime(LocalDateTime.now());
        user.setLastLoginIp(clientIp);
        sysUserService.updateById(user);
        // Mixin 模式：token 是 JWT（携带身份），会话落 Redis——登出/踢人/换发作废都靠会话记录
        StpUtil.login(user.getId(), new SaLoginParameter().setExtra(SaTokenAuthConfig.USERNAME_EXTRA,
                user.getUsername()));
        SaTokenInfo tokenInfo = StpUtil.getTokenInfo();
        return new LoginVo(tokenInfo.getTokenName(), tokenInfo.getTokenValue(), user.getId());
    }

    /**
     * 登录失败同时记用户名与 IP 两个维度的计数。
     *
     * @param username 登录名
     * @param ip       客户端 IP
     */
    private void recordLoginFailure(String username, String ip) {
        loginAttemptService.recordFailure(username);
        loginAttemptService.recordIpFailure(ip);
    }
}
