package com.zjc.demo.common.constant.system;

import java.util.List;
import java.util.Map;

/**
 * 角色 → 权限点映射目录（RBAC 的「表驱动」部分）。
 *
 * <p>
 * 权限点不入库：内置角色的映射在这里静态声明，{@code admin} 直接放行全部权限；
 * fork 项目要表驱动时，加 {@code sys_role_permission} 表并把
 * {@code PermissionInterceptor} 的取数换成查询即可，注解与接口零改动。
 *
 * <p>
 * 权限点命名：{@code 模块:资源:动作}，与 {@code @RequiresPermission} 的取值一一对应，
 * 改名要同步两处（编译期不校验，测试兜底）。
 *
 * @author jiancai.zhong
 */
public final class RolePermission {

    /**
     * 内置超管角色码：持有它的用户跳过权限点比对，直接放行。
     */
    public static final String ADMIN = "admin";

    // ---- 权限点常量：与各接口 @RequiresPermission 的取值一一对应 ----

    /** 用户查询（详情 / 分页） */
    public static final String SYS_USER_QUERY = "sys:user:query";
    /** 用户新增 */
    public static final String SYS_USER_CREATE = "sys:user:create";
    /** 用户修改（含状态） */
    public static final String SYS_USER_UPDATE = "sys:user:update";
    /** 用户删除 */
    public static final String SYS_USER_DELETE = "sys:user:delete";
    /** 用户踢下线（强制该账号全部登录端失效） */
    public static final String SYS_USER_KICK = "sys:user:kick";
    /** 用户 Excel 导出 */
    public static final String SYS_USER_EXPORT = "sys:user:export";
    /** 用户 Excel 导入 */
    public static final String SYS_USER_IMPORT = "sys:user:import";
    /** 角色管理（增删查） */
    public static final String SYS_ROLE_MANAGE = "sys:role:manage";
    /** 用户角色分配 */
    public static final String SYS_USER_ROLE_ASSIGN = "sys:user:role:assign";
    /** 日志查询（接口调用日志 / 报错日志的列表与详情） */
    public static final String SYS_LOG_QUERY = "sys:log:query";
    /** 邮件模板查询（详情 / 分页） */
    public static final String SYS_MAIL_TEMPLATE_QUERY = "sys:mail:template:query";
    /** 邮件模板新增 */
    public static final String SYS_MAIL_TEMPLATE_CREATE = "sys:mail:template:create";
    /** 邮件模板修改 */
    public static final String SYS_MAIL_TEMPLATE_UPDATE = "sys:mail:template:update";
    /** 邮件模板删除 */
    public static final String SYS_MAIL_TEMPLATE_DELETE = "sys:mail:template:delete";
    /** 邮件发送（测试发送 / 失败重发） */
    public static final String SYS_MAIL_SEND = "sys:mail:send";
    /** 邮件发送记录查询（列表 / 详情） */
    public static final String SYS_MAIL_RECORD_QUERY = "sys:mail:record:query";

    /**
     * 普通角色 → 权限点集合。放行即生效，粒度到权限点；
     * 角色码必须与 sys_role.code 一致。
     *
     * <p>
     * {@code user} 为内置示例角色（种子数据同步插入）：只读查询 + 邮件发送，
     * 不含任何写操作权限——fork 者按业务给自建角色在这里登记，未登记角色无任何权限。
     */
    private static final Map<String, List<String>> ROLE_PERMISSIONS = Map.of(
            "user", List.of(SYS_USER_QUERY, SYS_LOG_QUERY,
                    SYS_MAIL_TEMPLATE_QUERY, SYS_MAIL_RECORD_QUERY, SYS_MAIL_SEND));

    /**
     * 解析角色对应的权限点合集：{@value #ADMIN} 返回 {@code *}（全放行），
     * 其余角色按 {@link #ROLE_PERMISSIONS} 取交集合集，未登记的角色返回空集合。
     *
     * @param roleCode 角色码
     * @return 权限点列表，{@code *} 表示全部放行；无权限返回空列表
     */
    public static List<String> permissionsOf(String roleCode) {
        if (ADMIN.equals(roleCode)) {
            return List.of("*");
        }
        return ROLE_PERMISSIONS.getOrDefault(roleCode, List.of());
    }

    /**
     * 工具类不实例化。
     */
    private RolePermission() {
    }
}
