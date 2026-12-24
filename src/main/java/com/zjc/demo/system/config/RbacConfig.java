package com.zjc.demo.system.config;

import com.zjc.demo.system.security.PermissionInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * RBAC 拦截器注册：{@code PermissionInterceptor} 必须晚于 SaInterceptor 执行，
 * 所以 order 显式拉到 200（SaInterceptor 固定 100）。
 *
 * <p>
 * 单独成类而非塞进 SaTokenAuthConfig：鉴权登录校验属于 core，权限比对依赖 system 模块的
 * 用户角色服务，分层上 core 不能反向依赖业务模块。
 *
 * @author jiancai.zhong
 */
@Configuration
public class RbacConfig implements WebMvcConfigurer {

    /**
     * 权限拦截器，晚于登录校验执行。
     */
    private final PermissionInterceptor permissionInterceptor;

    /**
     * 构造注入。
     *
     * @param permissionInterceptor 权限拦截器
     */
    public RbacConfig(PermissionInterceptor permissionInterceptor) {
        this.permissionInterceptor = permissionInterceptor;
    }

    /**
     * 注册权限拦截器，拦截全部路径（无注解的接口在拦截器内部直接放行）。
     *
     * @param registry 拦截器注册表
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(permissionInterceptor).order(200);
    }
}
