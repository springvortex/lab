package com.zjc.demo.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.zjc.demo.common.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import java.io.Serial;

/**
 * 系统角色实体，对应 {@code public.sys_role} 表。
 *
 * <p>
 * 角色码 {@code code} 是权限映射的锚点（见 RolePermission），改码要同步常量表。
 * id、审计字段、逻辑删除继承自 {@link BaseEntity}。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
@TableName("sys_role")
public class SysRole extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 角色码，未删除的行唯一，代码按它映射权限点。
     */
    private String code;

    /**
     * 角色名称。
     */
    private String name;

    private String remark;
}
