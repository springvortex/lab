package com.zjc.demo.system.dto;

import lombok.Getter;
import lombok.Setter;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import com.zjc.demo.core.security.PasswordStrength;
import jakarta.validation.constraints.Size;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;

/**
 * 新增 / 修改系统用户的入参。
 *
 * <p>
 * 刻意不继承 {@code BaseEntity}：基类里的 id、deleted、审计字段由服务端掌管，暴露给前端等于让客户端
 * 能绕开逻辑删除。{@code password} 留空表示不修改密码。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysUserDto implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 登录名，必填。
     */
    @NotBlank(message = "{validation.username.blank}")
    @Size(max = 64, message = "{validation.username.size}")
    private String username;

    /**
     * 密码，新增时必填，修改时留空表示不改动。
     */
    @PasswordStrength
    @Size(max = 128, message = "{validation.password.size}")
    private String password;

    @Size(max = 64, message = "{validation.nickname.size}")
    private String nickname;

    @Size(max = 64, message = "{validation.realname.size}")
    private String realName;

    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "{validation.phone.format}")
    private String phone;

    @Email(message = "{validation.email.format}")
    @Size(max = 128, message = "{validation.email.size}")
    private String email;

    @Size(max = 255, message = "{validation.avatar.size}")
    private String avatar;

    /**
     * 性别：0 未知 / 1 男 / 2 女。
     */
    private Integer gender;

    private LocalDate birthday;

    /**
     * 状态：0 禁用 / 1 启用 / 2 锁定，留空时服务端取 1。
     */
    private Integer status;

    private Long deptId;

    @Size(max = 500, message = "{validation.remark.size}")
    private String remark;
}
