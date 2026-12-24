package com.zjc.demo.system.security;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 权限点注解：标注在 Controller 方法上，由 {@link PermissionInterceptor} 在登录校验之后比对。
 *
 * <p>
 * 只声明「进这个接口需要哪个权限点」，权限点与角色的映射见 RolePermission；
 * 持有 {@code admin} 角色直通全部接口。未标注本注解的接口只要登录即可访问。
 *
 * @author jiancai.zhong
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RequiresPermission {

    /**
     * 所需权限点，取值见 RolePermission 的常量。
     *
     * @return 权限点，如 {@code sys:user:create}
     */
    String value();
}
