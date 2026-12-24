package com.zjc.demo.core.security;

import cn.dev33.satoken.stp.StpUtil;
import com.zjc.demo.core.config.SaTokenAuthConfig;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

/**
 * 当前登录用户上下文工具：对 StpUtil 的薄封装，统一异常口径。
 *
 * <p>
 * 无状态 JWT 模式下用户名存在 token extra（登录时写入，见 SaTokenAuthConfig），
 * 读它不查库；任何方法都不抛登录异常——业务代码用 {@code isLogin()} 自行分支。
 *
 * @author jiancai.zhong
 */
public final class CurrentUser {

    /**
     * 工具类不实例化。
     */
    private CurrentUser() {
    }

    /**
     * 当前是否已登录。
     *
     * @return 已登录返回 {@code true}
     */
    public static boolean isLogin() {
        return StpUtil.isLogin();
    }

    /**
     * 当前用户主键。未登录时调用属调用方 bug，直接抛未登录异常暴露问题。
     *
     * @return 用户主键
     */
    public static Long id() {
        return StpUtil.getLoginIdAsLong();
    }

    /**
     * 当前用户名（登录时写入 JWT extra），未登录或解析异常返回 {@code null}。
     *
     * @return 用户名
     */
    public static String username() {
        try {
            Object extra = StpUtil.getExtra(SaTokenAuthConfig.USERNAME_EXTRA);
            return extra != null ? extra.toString() : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 取客户端 IP：走网关时优先 X-Forwarded-For 的第一个值，否则取直连地址。
     *
     * <p>
     * 与 SysUserController / GlobalExceptionHandler 的同名逻辑一致；三处本应收敛到这里，
     * 限流切面与鉴权链路先用它，Controller 内的登录 IP 维持原样避免与已有测试的桩语义耦合。
     *
     * @param request 当前请求
     * @return 客户端 IP
     */
    public static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        return StringUtils.hasText(forwarded) ? forwarded.split(",")[0].trim() : request.getRemoteAddr();
    }
}
