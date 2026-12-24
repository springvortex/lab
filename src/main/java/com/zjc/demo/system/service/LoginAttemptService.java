package com.zjc.demo.system.service;

/**
 * 登录失败计数与临时锁定。同一登录名连续失败达到阈值后锁一段时间，期间登录直接拒绝，
 * 与 {@code UserStatus.LOCKED}（管理员手工锁号）互不影响。
 *
 * <p>
 * 登录成功必须调用 {@link #clear(String)} 清零，否则正常用户可能被历史失败误锁。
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
     * 清空登录名的失败计数（登录成功时调用）。
     *
     * @param username 登录名
     */
    void clear(String username);
}
