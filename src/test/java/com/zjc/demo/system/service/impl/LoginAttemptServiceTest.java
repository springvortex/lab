package com.zjc.demo.system.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link LoginAttemptServiceImpl} 纯单元测试，不起 Spring。
 * 锁定到期的自动解锁逻辑依赖真实时间流逝，不在单测覆盖范围内。
 *
 * @author jiancai.zhong
 */
@DisplayName("登录失败锁定")
class LoginAttemptServiceTest {

    private final LoginAttemptServiceImpl service = new LoginAttemptServiceImpl();

    @Test
    @DisplayName("无失败记录 → 未锁定")
    void freshUserNotLocked() {
        assertThat(service.isLocked("tom")).isFalse();
    }

    @Test
    @DisplayName("失败未达阈值 → 未锁定")
    void belowThresholdNotLocked() {
        for (int i = 0; i < LoginAttemptServiceImpl.MAX_FAILURES - 1; i++) {
            service.recordFailure("tom");
        }
        assertThat(service.isLocked("tom")).isFalse();
    }

    @Test
    @DisplayName("连续失败达阈值 → 锁定")
    void thresholdTriggersLock() {
        for (int i = 0; i < LoginAttemptServiceImpl.MAX_FAILURES; i++) {
            service.recordFailure("tom");
        }
        assertThat(service.isLocked("tom")).isTrue();
    }

    @Test
    @DisplayName("clear 清零 → 解锁")
    void clearResetsCount() {
        for (int i = 0; i < LoginAttemptServiceImpl.MAX_FAILURES; i++) {
            service.recordFailure("tom");
        }
        service.clear("tom");
        assertThat(service.isLocked("tom")).isFalse();
    }

    @Test
    @DisplayName("不同登录名互不影响")
    void usernamesIsolated() {
        for (int i = 0; i < LoginAttemptServiceImpl.MAX_FAILURES; i++) {
            service.recordFailure("tom");
        }
        assertThat(service.isLocked("jerry")).isFalse();
    }

    @Test
    @DisplayName("IP 失败未达阈值 → 不限流")
    void ipBelowThresholdNotThrottled() {
        for (int i = 0; i < LoginAttemptServiceImpl.MAX_IP_FAILURES - 1; i++) {
            service.recordIpFailure("10.0.0.1");
        }
        assertThat(service.isIpThrottled("10.0.0.1")).isFalse();
    }

    @Test
    @DisplayName("IP 窗口内失败达阈值 → 限流")
    void ipThresholdTriggersThrottle() {
        for (int i = 0; i < LoginAttemptServiceImpl.MAX_IP_FAILURES; i++) {
            service.recordIpFailure("10.0.0.1");
        }
        assertThat(service.isIpThrottled("10.0.0.1")).isTrue();
    }

    @Test
    @DisplayName("不同 IP 互不影响")
    void ipsIsolated() {
        for (int i = 0; i < LoginAttemptServiceImpl.MAX_IP_FAILURES; i++) {
            service.recordIpFailure("10.0.0.1");
        }
        assertThat(service.isIpThrottled("10.0.0.2")).isFalse();
    }
}
