package com.zjc.demo.core.security;

import cn.dev33.satoken.stp.StpUtil;
import com.zjc.demo.core.config.SaTokenAuthConfig;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.util.StringUtils;

/**
 * 当前登录用户上下文工具：对 StpUtil 的薄封装，统一异常口径。
 *
 * <p>
 * 用户名存在 token extra（登录时写入，见 SaTokenAuthConfig），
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
     * 全仓唯一的取 IP 实现：日志切面、审计切面、异常兜底、鉴权链路、Controller
     * 登录 IP 统一调用这里，口径只有一处；非 HTTP 调用（request 为 null）返回 null。
     * XFF 仅在直连方为内网 / 回环（可信代理）时采纳且取最右一段（追加语义下不可伪造），
     * 防伪造请求头绕过 IP 限流与污染审计。
     *
     * @param request 当前请求，可为 null
     * @return 客户端 IP，request 为 null 时返回 null
     */
    public static String clientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String remote = request.getRemoteAddr();
        String forwarded = request.getHeader("X-Forwarded-For");
        // 只有直连方是内网/回环（真正的反向代理）才信任 XFF，且取最右一段——
        // nginx 默认 proxy_add_x_forwarded_for 是“保留原值再追加”，客户端自带的
        // 伪造段排在左侧，最右一段是可信代理最近一跳写入的，攻击者无法控制；
        // 多级代理下最右是上一级代理地址（保守但不可伪造）。公网直连一律取 remoteAddr
        if (StringUtils.hasText(forwarded) && isPrivateAddress(remote)) {
            String[] segments = forwarded.split(",");
            return segments[segments.length - 1].trim();
        }
        return remote;
    }

    /**
     * 直连地址是否为内网 / 回环 / 链路本地：决定 XFF 是否可信。
     *
     * @param ip 直连 IP
     * @return 私有地址返回 true（可信代理）
     */
    private static boolean isPrivateAddress(String ip) {
        try {
            var addr = java.net.InetAddress.getByName(ip);
            return addr.isLoopbackAddress() || addr.isSiteLocalAddress()
                    || addr.isLinkLocalAddress() || addr.isAnyLocalAddress();
        } catch (Exception e) {
            // 解析失败按公网直连处理：不信 XFF，取直连地址
            return false;
        }
    }
}
