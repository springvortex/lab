package com.zjc.demo.core.ratelimit;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.zjc.demo.common.constant.web.ApiResponseConstant;
import com.zjc.demo.core.exception.BusinessException;
import com.zjc.demo.core.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * {@link RateLimit} 切面：固定窗口计数，超限抛 {@code BusinessException(429)}。
 *
 * <p>
 * 计数器按「业务名 + 窗口长度」分组共享（同业务同窗口必然同额度语义），维度值做缓存键；
 * Caffeine 的 {@code expireAfterWrite} 天然实现「到点重置」：首次写入后整窗递增，窗口过期整桶蒸发。
 * 缓存实例按窗口配置缓存，避免每请求建对象。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Aspect
@Component
public class RateLimitAspect {

    /**
     * 计数器缓存池：key = 业务名|窗口秒数，value 为该窗口配置的 Caffeine 计数缓存。
     */
    private final ConcurrentHashMap<String, Cache<String, AtomicLong>> counterPools = new ConcurrentHashMap<>();

    /**
     * 环绕增强：递增计数，超过上限抛 429。
     *
     * @param joinPoint 连接点
     * @param rateLimit 注解配置
     * @return 目标方法返回值
     * @throws Throwable 目标方法异常
     */
    @Around("@annotation(rateLimit)")
    public Object around(ProceedingJoinPoint joinPoint, RateLimit rateLimit) throws Throwable {
        Cache<String, AtomicLong> counters = countersOf(joinPoint, rateLimit);
        long count = counters.get(resolveDimensionKey(rateLimit.dimension()), key -> new AtomicLong())
                .incrementAndGet();
        if (count > rateLimit.max()) {
            log.warn("接口限流触发: name={}, dimension={}, count={}, max={}, window={}s",
                    rateLimit.name(), rateLimit.dimension(), count, rateLimit.max(), rateLimit.windowSeconds());
            throw new BusinessException(ApiResponseConstant.TOO_MANY_REQUESTS.code(),
                    "请求过于频繁，请稍后再试");
        }
        return joinPoint.proceed();
    }

    /**
     * 取（或建）当前注解对应的计数缓存：同一「业务名 + 窗口」共用，缓存过期时间即窗口长度。
     *
     * @param joinPoint 连接点，未显式命名时用它推导默认业务名
     * @param rateLimit 注解配置
     * @return 计数缓存
     */
    private Cache<String, AtomicLong> countersOf(ProceedingJoinPoint joinPoint, RateLimit rateLimit) {
        String businessName = StringUtils.hasText(rateLimit.name()) ? rateLimit.name() : defaultName(joinPoint);
        String poolKey = businessName + "|" + rateLimit.windowSeconds();
        return counterPools.computeIfAbsent(poolKey,
                key -> Caffeine.newBuilder()
                        .expireAfterWrite(Duration.ofSeconds(rateLimit.windowSeconds()))
                        .maximumSize(100_000)
                        .build());
    }

    /**
     * 未显式命名时的默认业务名：{@code 类名.方法名}，同一方法的所有调用稳定命中同一缓存池。
     *
     * @param joinPoint 连接点
     * @return 默认业务名
     */
    private String defaultName(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        return signature.getDeclaringType().getSimpleName() + "." + signature.getName();
    }

    /**
     * 解析限流维度键：IP / 用户主键 / 全局。非 HTTP 或未登录场景统一落 {@code no-http} 桶，
     * 保证注解在非 Web 调用（定时任务、单元测试）下也能安全降级，不会因取不到上下文而抛异常。
     *
     * @param dimension 维度
     * @return 维度键
     */
    private String resolveDimensionKey(RateLimit.Dimension dimension) {
        return switch (dimension) {
            case GLOBAL -> "global";
            case USER -> safeIsLogin() ? "user:" + safeUserId() : "no-http";
            case IP -> {
                HttpServletRequest request = currentRequest();
                yield request != null ? "ip:" + CurrentUser.clientIp(request) : "no-http";
            }
        };
    }

    /**
     * Sa-Token 上下文的登录判断，上下文缺失（非 Web 场景）返回未登录。
     *
     * @return 已登录返回 {@code true}
     */
    private boolean safeIsLogin() {
        try {
            return CurrentUser.isLogin();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Sa-Token 上下文的用户主键读取，仅在 {@link #safeIsLogin()} 为 {@code true} 后调用。
     *
     * @return 用户主键
     */
    private Long safeUserId() {
        try {
            return CurrentUser.id();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 当前请求，非 HTTP 调用返回 {@code null}。
     *
     * @return 当前请求
     */
    private HttpServletRequest currentRequest() {
        ServletRequestAttributes attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        return attrs != null ? attrs.getRequest() : null;
    }
}
