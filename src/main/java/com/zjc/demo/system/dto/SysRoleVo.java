package com.zjc.demo.system.dto;

import com.zjc.demo.system.entity.SysRole;
import java.io.Serial;
import java.io.Serializable;
import lombok.Getter;
import lombok.Setter;

/**
 * 角色的出参——sys_role 对外的白名单视图：主键与三个业务列。
 *
 * <p>
 * 审计五件套（{@code createBy/updateBy/createTime/updateTime/deleted}）不进契约；
 * 由 {@code SysRoleConverter} 从 {@link SysRole} 编译期映射，Entity 新增字段不会
 * 自动泄漏到接口响应。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysRoleVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;

    /**
     * 角色码，权限点比对的标识（如 admin、auditor）。
     */
    private String code;

    private String name;

    private String remark;
}
