package com.zjc.demo.system.service;

/**
 * 登录失败计数与临时锁定：登录名维度（连续失败达到阈值后锁一段时间，期间登录直接拒绝）与
 * 客户端 IP 维度（窗口内失败过多则限流）两条线，均与 {@code UserStatus.LOCKED}（管理员手工锁号）
 * 互不影响。
 *
 * <p>
 * 登录成功必须调用 {@link #clear(String)} 清零用户名维度，否则正常用户可能被历史失败误锁；
 * IP 维度不因登录成功清零，只随窗口过期衰减。
 *
 * @author jiancai.zhong
 */
public interface LoginAttemptService {

    /**
     * 判断登录名是否处于临时锁定期。
     *
     * @param username 登录名
     * @return 锁定期内返回 {@code true}
     */
    boolean isLocked(String username);

    /**
     * 记一次登录失败。达到阈值时开始计时锁定；锁定期已过则计数从零重新开始。
     *
     * @param username 登录名
     */
    void recordFailure(String username);

    /**
     * 判断客户端 IP 是否处于限流窗口内（窗口内失败次数达到阈值）。
     *
     * @param ip 客户端 IP
     * @return 被限流返回 {@code true}
     */
    boolean isIpThrottled(String ip);

    /**
     * 记一次 IP 维度的登录失败。窗口内累计达到阈值则限流到窗口结束；窗口过期后从零重新计数。
     *
     * @param ip 客户端 IP
     */
    void recordIpFailure(String ip);

    /**
     * 清空登录名的失败计数（登录成功时调用）。
     *
     * @param username 登录名
     */
    void clear(String username);
}
