package com.zjc.demo.system.service.impl;

import com.zjc.demo.system.service.LoginAttemptService;
import org.springframework.stereotype.Service;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link LoginAttemptService} 的默认实现：单机内存计数，不落库、不进 Redis。
 *
 * <p>
 * 代价是重启即清零、多实例各算各的，模板场景够用；接集群时换成 Redis 实现，只替换本类，
 * 接口与调用方不动（与 {@code JasyptService} 预留 KMS 替换是同一个思路）。
 * 内存 key 数量与失败过的登录名数成正比，量级可控；换 Redis 后由其过期机制兜底。
 *
 * @author jiancai.zhong
 */
@Service
public class LoginAttemptServiceImpl implements LoginAttemptService {

    /**
     * 允许的最大连续失败次数，达到即触发临时锁定。
     */
    static final int MAX_FAILURES = 5;

    /**
     * 临时锁定时长，到期自动解锁，计数随之清零。
     */
    static final Duration LOCK_DURATION = Duration.ofMinutes(15);

    /**
     * 失败计数快照。{@code lockedUntil} 非 {@code null} 表示处于锁定期。
     */
    private record Attempt(int failures, Instant lockedUntil) {
    }

    private final ConcurrentHashMap<String, Attempt> attempts = new ConcurrentHashMap<>();

    /**
     * {@inheritDoc}
     *
     * @param username 登录名
     * @return 锁定期内返回 {@code true}
     */
    @Override
    public boolean isLocked(String username) {
        Attempt attempt = attempts.get(username);
        Instant lockedUntil = attempt == null ? null : attempt.lockedUntil();
        return lockedUntil != null && Instant.now().isBefore(lockedUntil);
    }

    /**
     * {@inheritDoc}
     *
     * @param username 登录名
     */
    @Override
    public void recordFailure(String username) {
        attempts.compute(username, (key, prev) -> {
            Instant now = Instant.now();
            if (prev != null && prev.lockedUntil() != null) {
                // 正常流程锁定期内不会再走到这里（登录入口先拒），此处只防并发：
                // 未过期保持原锁不动，已过期则从零重新计数
                return now.isBefore(prev.lockedUntil()) ? prev : new Attempt(1, null);
            }
            int failures = (prev == null ? 0 : prev.failures()) + 1;
            return failures >= MAX_FAILURES ? new Attempt(failures, now.plus(LOCK_DURATION))
                    : new Attempt(failures, null);
        });
    }

    /**
     * {@inheritDoc}
     *
     * @param username 登录名
     */
    @Override
    public void clear(String username) {
        attempts.remove(username);
    }
}
