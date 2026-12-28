package com.zjc.demo.system.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.Serial;
import java.io.Serializable;

/**
 * 新建角色入参。
 *
 * <p>
 * 角色码是权限映射锚点（见 RolePermission），限定小写字母 / 数字 / 连字符，
 * 防止与常量表对不上；fork 改成表驱动时可放宽。
 *
 * @author jiancai.zhong
 */
@Schema(description = "新建角色入参")
public record SysRoleDto(
        @Schema(description = "角色码，小写字母/数字/连字符", example = "auditor")
        @NotBlank(message = "{validation.role.code.blank}")
        @Size(max = 64, message = "{validation.role.code.size}")
        @Pattern(regexp = "^[a-z0-9][a-z0-9-]*$", message = "{validation.role.code.pattern}")
        String code,

        @Schema(description = "角色名称")
        @NotBlank(message = "{validation.role.name.blank}")
        @Size(max = 64, message = "{validation.role.name.size}")
        String name,

        @Schema(description = "备注")
        @Size(max = 500, message = "{validation.role.remark.size}")
        String remark) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
}
