package com.zjc.demo.core.ratelimit;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 通用接口限流注解：固定窗口计数（Caffeine 实现），超限抛 429。
 *
 * <p>
 * 与登录失败锁定（LoginAttemptService，记「失败」）不同，本注解按「调用次数」限流，
 * 适合导出、上传这类重操作。计数在单机内存：重启清零、多实例各算各的，
 * 接 Redis 只需替换切面实现，注解与接口不动。
 *
 * @author jiancai.zhong
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RateLimit {

    /**
     * 限流业务名：同一业务名 + 窗口共用一组计数器。不填取「类名.方法名」。
     *
     * @return 业务名
     */
    String name() default "";

    /**
     * 窗口内允许的最大调用次数。
     *
     * @return 最大次数
     */
    int max() default 10;

    /**
     * 计数窗口长度（秒）。窗口起点是首个请求到达时刻，到点重置。
     *
     * @return 窗口秒数
     */
    int windowSeconds() default 60;

    /**
     * 限流维度。
     *
     * @return 维度
     */
    Dimension dimension() default Dimension.IP;

    /**
     * 限流维度：按客户端 IP、按登录用户、还是全局共享额度。
     */
    enum Dimension {
        /**
         * 按客户端 IP（X-Forwarded-For 优先）。
         */
        IP,
        /**
         * 按登录用户主键，未登录请求落到同一桶（行为等同 GLOBAL）。
         */
        USER,
        /**
         * 全局共享额度，适合保护稀缺资源。
         */
        GLOBAL
    }
}
