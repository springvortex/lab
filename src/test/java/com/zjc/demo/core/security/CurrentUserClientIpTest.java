package com.zjc.demo.core.security;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * {@link CurrentUser#clientIp(HttpServletRequest)} 的 XFF 信任语义守卫。
 *
 * <p>
 * 三条安全语义：公网直连时 XFF 一律不可信（伪造即可绕过 IP 限流）；内网代理直连时
 * 采纳且取最右一段（nginx 默认 proxy_add_x_forwarded_for 是“保留原值再追加”，
 * 客户端伪造的段排在左侧，最右段由可信代理写入，攻击者控制不了）；单段 XFF 即末段。
 *
 * @author jiancai.zhong
 */
@DisplayName("clientIp 的 XFF 信任语义")
class CurrentUserClientIpTest {

    /**
     * 内网代理直连 + 多段 XFF：取最右一段（可信代理最近一跳写入的），伪造的首段不生效。
     */
    @Test
    @DisplayName("内网代理直连：取 XFF 最右一段，伪造首段无效")
    void privateProxyTakesRightmostSegment() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.1.10");
        request.addHeader("X-Forwarded-For", "1.2.3.4, 8.8.8.8");
        assertThat(CurrentUser.clientIp(request)).isEqualTo("8.8.8.8");
    }

    /**
     * 公网直连：XFF 整体不可信，取直连地址。
     */
    @Test
    @DisplayName("公网直连：XFF 整体忽略")
    void publicDirectConnectionIgnoresXff() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("203.0.113.5");
        request.addHeader("X-Forwarded-For", "1.2.3.4");
        assertThat(CurrentUser.clientIp(request)).isEqualTo("203.0.113.5");
    }

    /**
     * 内网直连且单段 XFF：单段即末段（一级代理场景）。
     */
    @Test
    @DisplayName("内网代理直连单段 XFF：即该段")
    void singleSegmentIsTaken() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.2");
        request.addHeader("X-Forwarded-For", "9.9.9.9");
        assertThat(CurrentUser.clientIp(request)).isEqualTo("9.9.9.9");
    }

    /**
     * 内网直连但未带 XFF：取直连地址。
     */
    @Test
    @DisplayName("无 XFF：取直连地址")
    void noHeaderFallsBackToRemoteAddr() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.1.10");
        assertThat(CurrentUser.clientIp(request)).isEqualTo("192.168.1.10");
    }

    /**
     * 空白 XFF（header 存在但无有效内容）：等同无 XFF。
     */
    @Test
    @DisplayName("空白 XFF：取直连地址")
    void blankHeaderFallsBackToRemoteAddr() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("192.168.1.10");
        request.addHeader("X-Forwarded-For", "  ");
        assertThat(CurrentUser.clientIp(request)).isEqualTo("192.168.1.10");
    }
}
