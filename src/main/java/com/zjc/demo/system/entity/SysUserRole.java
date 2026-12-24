package com.zjc.demo.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.zjc.demo.common.entity.BaseEntity;
import lombok.Getter;
import lombok.Setter;
import java.io.Serial;

/**
 * 用户角色绑定实体，对应 {@code public.sys_user_role} 表。
 *
 * <p>
 * 同一用户同一角色只绑一次（部分唯一索引约束未删除行）；解绑走逻辑删除，
 * 之后可重新绑定同一角色。id、审计字段、逻辑删除继承自 {@link BaseEntity}。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
@TableName("sys_user_role")
public class SysUserRole extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 用户主键，sys_user.id。
     */
    private Long userId;

    /**
     * 角色主键，sys_role.id。
     */
    private Long roleId;
}
