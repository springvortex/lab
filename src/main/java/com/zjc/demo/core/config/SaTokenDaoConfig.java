package com.zjc.demo.core.config;

import cn.dev33.satoken.dao.SaTokenDao;
import cn.dev33.satoken.dao.SaTokenDaoDefaultImpl;
import cn.dev33.satoken.dao.SaTokenDaoForRedisTemplate;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * Sa-Token 会话存储的 Redis Dao 注册。
 *
 * <p>
 * 为什么手动注册：官方 {@code sa-token-redis-template} 把 dao 类直接列在
 * {@code AutoConfiguration.imports} 里自动注册，无参构造出来的实例未执行
 * {@code init(factory)}，内部模板为 null，登录写会话直接 NPE——并且它是带
 * {@code @Autowired} 的无注解类，{@code spring.autoconfigure.exclude} 对它
 * 无法稳定生效。所以这里以 {@link AutoConfiguration} 注册（声明在
 * {@code META-INF/spring/...AutoConfiguration.imports}）、{@code @Primary}
 * 消除双 bean 歧义，在 {@link DataRedisAutoConfiguration} 之后以正确姿势初始化。
 *
 * <p>
 * 连接归属：Redis 模式下连 {@code spring.data.redis}——sa-token 的 key 自带
 * {@code satoken:} 前缀，与业务缓存天然隔离，单实例 Redis 无需独立连接。
 *
 * <p>
 * fail-fast：redis 语义下 Redis 装配缺失（模板 bean 不存在）直接抛错阻止启动，
 * 不静默降级内存——多实例会话共享是安全底线；内存实现必须显式声明 dao-mode=memory。
 *
 * <p>
 * 测试开关：auto 系列 dao 在 {@code init(factory)} 时会把自身静态绑定到 SaManager，
 * 且绑定不随后续上下文关闭而解开——测试上下文若创建 Redis dao，关闭后的停止态
 * 连接工厂会毒化所有后续测试的登录链路。测试配置固定 {@code sa-token.dao-mode: memory}
 * 强制内存实现；生产不配置该属性，默认走 Redis。
 *
 * @author jiancai.zhong
 */
@AutoConfiguration(after = DataRedisAutoConfiguration.class)
public class SaTokenDaoConfig {

    /**
     * dao 实现开关：{@code memory} 强制内存实现（测试上下文防静态绑定污染），其余值走 Redis。
     */
    private static final String MODE_MEMORY = "memory";

    /**
     * Sa-Token Dao：按 dao-mode 开关选择实现。
     *
     * @param mode             实现开关（sa-token.dao-mode，测试配置为 memory）
     * @param templateProvider StringRedisTemplate 的延迟提供者，允许环境中不存在
     * @return dao 实例
     */
    @Bean
    @Primary
    public SaTokenDao saTokenDao(@Value("${sa-token.dao-mode:redis}") String mode,
            ObjectProvider<StringRedisTemplate> templateProvider) {
        if (MODE_MEMORY.equalsIgnoreCase(mode)) {
            return new SaTokenDaoDefaultImpl();
        }
        StringRedisTemplate template = templateProvider.getIfAvailable();
        if (template == null) {
            // Redis 语义（显式开关或默认）但装配缺失：fail-fast 而不是静默降级——
            // 多实例部署下内存 dao 会导致会话互不相通（登录态/踢人失效），是安全隐患。
            // 想用内存实现必须显式声明 sa-token.dao-mode=memory，语义清晰可检索。
            throw new IllegalStateException("""
                    Redis 装配缺失但 sa-token dao 语义是 redis：多实例下静默降级内存会导致会话不共享。\
                    显式配置 sa-token.dao-mode=memory 或恢复 spring-boot-starter-data-redis 装配后重启。""");
        }
        SaTokenDaoForRedisTemplate dao = new SaTokenDaoForRedisTemplate();
        dao.init(template.getConnectionFactory());
        return dao;
    }
}
