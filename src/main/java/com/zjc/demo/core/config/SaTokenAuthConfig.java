package com.zjc.demo.core.config;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.jwt.StpLogicJwtForMixin;
import cn.dev33.satoken.stp.StpUtil;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 集成配置（JWT Mixin 混入模式 + Redis 会话）。
 *
 * <p>
 * Sa-Token 1.46 的 Boot4 starter 只注册上下文过滤器（见 {@code SaTokenContextRegister}），
 * 既不绑定 {@code sa-token.*} 配置属性，也不负责切换 JWT 逻辑，所以这里统一收口：
 * <ol>
 * <li>用 Spring Binder 把 {@code sa-token.*} 配置绑定进 {@link SaManager}；
 * <li>把全局 StpLogic 换成 {@link StpLogicJwtForMixin}——token 仍是 JWT（携带 loginId），
 *     但会话与 token 状态落在 Redis（见 application-redis.yaml 的 alone-redis 连接），
 *     踢人下线、登出、活跃续期全部可用；
 * <li>上下文用混合实现 {@link SaTokenContextHybrid}——starter 过滤器链写入的 ThreadLocal box
 *     与 RequestContextHolder 只读路径并存，运行期、@SpringBootTest 与 @WebMvcTest 切片三态一致；
 * <li>注册 {@link SaInterceptor}：除登录与文档端点外全部要求已登录。
 * </ol>
 *
 * <p>
 * 从 Stateless 迁来的说明：纯无状态 JWT 不依赖 Redis，但服务端不存会话，踢人 / 登出 /
 * 续期都无法实现；Mixin 用「JWT 携带身份 + Redis 掌管状态」折中——校验时先本地验签 JWT
 * 再查 Redis 会话，踢掉会话后 token 立即失效。代价是登录 / 校验依赖 Redis 可用
 * （见 LoginAttemptService 的说明：锁定发生在签发之前，不受影响）。
 *
 * @author jiancai.zhong
 */
@Configuration
public class SaTokenAuthConfig implements WebMvcConfigurer {

    /** sa-token 配置属性前缀 */
    private static final String PREFIX = "sa-token";

    /**
     * JWT extra 里的用户名 key：登录时写入，接口日志的 username 冗余列从 token 解析，落库不用查库。
     */
    public static final String USERNAME_EXTRA = "username";

    /**
     * 登录与开放端点白名单：这些路径不走登录校验
     */
    private static final String[] EXCLUDE_PATHS = {
            "/api/sys/login",
            "/error",
            "/actuator/**",
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/doc.html",
            "/webjars/**",
            "/favicon.ico"
    };

    /**
     * 应用环境，用于绑定 {@code sa-token.*} 配置
     */
    @Resource
    private Environment environment;

    /**
     * 绑定配置、切换全局 StpLogic 与上下文实现，保证运行期与切片测试行为一致。
     */
    @PostConstruct
    public void init() {
        cn.dev33.satoken.config.SaTokenConfig config = Binder.get(environment)
                .bind(PREFIX, Bindable.of(cn.dev33.satoken.config.SaTokenConfig.class))
                .orElseGet(cn.dev33.satoken.config.SaTokenConfig::new);
        SaManager.setConfig(config);
        StpLogicJwtForMixin stpLogic = new StpLogicJwtForMixin();
        // StpUtil 的静态门面与 SaManager 的注册表都指向同一实例，两条路都通
        StpUtil.setStpLogic(stpLogic);
        SaManager.putStpLogic(stpLogic);
        SaManager.setSaTokenContext(new SaTokenContextHybrid());
    }

    /**
     * 登录校验拦截器：未登录请求抛 NotLoginException，由 GlobalExceptionHandler 统一翻译成 401。
     *
     * <p>
     * order 固定 100：RBAC 的 {@code PermissionInterceptor} 注册为 200，
     * 必须先保证已登录、拿到用户主键后才有资格做权限比对。
     *
     * @param registry 拦截器注册表
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/**")
                .excludePathPatterns(EXCLUDE_PATHS)
                .order(100);
    }
}
