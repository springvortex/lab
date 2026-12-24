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
     * IP 维度允许的最大失败次数（窗口内），达到即限流到窗口结束。
     */
    static final int MAX_IP_FAILURES = 20;

    /**
     * IP 维度的失败计数窗口。
     */
    static final Duration IP_WINDOW = Duration.ofMinutes(10);

    /**
     * 失败计数快照。{@code lockedUntil} 非 {@code null} 表示处于锁定期。
     */
    private record Attempt(int failures, Instant lockedUntil) {
    }

    /**
     * IP 维度的失败计数快照，{@code windowStart} 为当前窗口起点。
     */
    private record IpFailures(int count, Instant windowStart) {
    }

    private final ConcurrentHashMap<String, Attempt> attempts = new ConcurrentHashMap<>();

    private final ConcurrentHashMap<String, IpFailures> ipFailures = new ConcurrentHashMap<>();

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
     * @param ip 客户端 IP
     * @return 被限流返回 {@code true}
     */
    @Override
    public boolean isIpThrottled(String ip) {
        IpFailures failures = ipFailures.get(ip);
        if (failures == null) {
            return false;
        }
        boolean inWindow = Instant.now().isBefore(failures.windowStart().plus(IP_WINDOW));
        return inWindow && failures.count() >= MAX_IP_FAILURES;
    }

    /**
     * {@inheritDoc}
     *
     * @param ip 客户端 IP
     */
    @Override
    public void recordIpFailure(String ip) {
        ipFailures.compute(ip, (key, prev) -> {
            Instant now = Instant.now();
            if (prev != null && now.isBefore(prev.windowStart().plus(IP_WINDOW))) {
                return new IpFailures(prev.count() + 1, prev.windowStart());
            }
            return new IpFailures(1, now);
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
