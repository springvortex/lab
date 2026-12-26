package com.zjc.demo.system.dto;

import lombok.Getter;
import lombok.Setter;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.io.Serial;
import java.io.Serializable;

/**
 * 登录入参。密码传明文，传输层由 HTTPS 保护，服务端不做任何预处理。
 *
 * <p>
 * 刻意不继承 {@code BaseEntity}：基类里的 id、deleted、审计字段由服务端掌管，暴露给前端等于让客户端
 * 能绕开逻辑删除。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class LoginDto implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 登录名，必填。
     */
    @NotBlank(message = "{validation.username.blank}")
    @Size(max = 64, message = "{validation.username.size}")
    private String username;

    /**
     * 登录密码，明文。
     */
    @NotBlank(message = "{validation.password.blank}")
    @Size(max = 128, message = "{validation.password.size}")
    private String password;
}
