package com.zjc.demo.core.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import java.time.Duration;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 本地缓存配置：Caffeine 作为 {@link CacheManager} 实现，纯本地零外部依赖。
 *
 * <p>
 * 现有用途：{@code sys:user:roles}（鉴权热路径的角色码查询，见 SysUserRoleService）。
 * 业务要加缓存时直接 {@code @Cacheable} 声明新 cacheNames 即可，本管理器按需创建；
 * 集群部署要共享缓存时，把本 Bean 换成 RedisCacheManager，注解代码零改动。
 *
 * <p>
 * 注意限流 / 防重复提交的切面（core/ratelimit）没用 CacheManager——它们的键带窗口参数、
 * 生命周期由切面自管，独立 Caffeine 实例更直接。
 *
 * @author jiancai.zhong
 */
@Configuration
@EnableCaching
public class CacheConfig {

    /**
     * Caffeine 缓存管理器：写后 60 秒过期、最多一万条（按用户维度计，脚手架场景绰绰有余）。
     *
     * @return 缓存管理器
     */
    @Bean
    public CacheManager cacheManager() {
        CaffeineCacheManager cacheManager = new CaffeineCacheManager();
        cacheManager.setCaffeine(Caffeine.newBuilder()
                .expireAfterWrite(Duration.ofSeconds(60))
                .maximumSize(10_000));
        // 动态创建：@Cacheable 写了新的 cacheNames 无需改这里
        cacheManager.setAllowNullValues(false);
        return cacheManager;
    }
}
