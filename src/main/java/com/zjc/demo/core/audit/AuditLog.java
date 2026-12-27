package com.zjc.demo.core.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 操作审计注解：挂在管理类写操作上，由 {@link AuditAspect} 采集 before/after 变更
 * 并异步落库 sys_audit_log。只审计写操作，查询接口不挂。
 *
 * <p>
 * 使用示例（{@code objectIdParam} 指向方法参数名，切面按名取主键）：
 * <pre>{@code
 * @PutMapping("/api/sys/users/{id}")
 * @AuditLog(action = AuditAction.UPDATE, objectType = "SysUser", objectIdParam = "id")
 * public ApiResponse<Boolean> update(@PathVariable Long id, @RequestBody SysUserDto dto) { ... }
 * }</pre>
 *
 * <p>
 * 新增场景（主键在返回值里产生）不传 {@code objectIdParam}，切面从
 * {@code ApiResponse.data}（Long）取；操作描述留空时自动取 {@code @Operation(summary)}。
 *
 * @author jiancai.zhong
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditLog {

    /**
     * 操作类型，决定快照与 diff 的表达方式。
     */
    AuditAction action();

    /**
     * 业务模块名，如 system/user。
     */
    String module() default "system";

    /**
     * 操作对象类型，如 SysUser；快照提供方按此类型路由查询。
     */
    String objectType();

    /**
     * 对象主键的参数名（路径变量或入参字段），切面按名反射取值；
     * 留空表示主键在返回值里产生（新增场景，从 {@code ApiResponse.data} 取）。
     */
    String objectIdParam() default "";

    /**
     * 操作描述；留空时取方法上 {@code @Operation(summary)}。
     */
    String summary() default "";
}
