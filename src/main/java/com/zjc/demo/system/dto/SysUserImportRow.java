package com.zjc.demo.system.dto;

import cn.idev.excel.annotation.ExcelProperty;
import java.io.Serial;
import java.io.Serializable;
import lombok.Getter;
import lombok.Setter;

/**
 * 用户 Excel 导入行模型（导入用，表头与文件列一一对应）。
 *
 * <p>
 * 登录名与密码必填；性别列可空，取值 0/1/2（0 未知 / 1 男 / 2 女）。
 * 导入的密码为明文（示例模块的简化口径），落库前经 BCrypt 加密；生产建议改为
 * 固定初始密码 + 首次登录强制改密，避免明文密码在文件里流转。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysUserImportRow implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @ExcelProperty("登录名")
    private String username;

    @ExcelProperty("密码")
    private String password;

    @ExcelProperty("昵称")
    private String nickname;

    @ExcelProperty("真实姓名")
    private String realName;

    @ExcelProperty("手机号")
    private String phone;

    @ExcelProperty("邮箱")
    private String email;

    @ExcelProperty("性别")
    private Integer gender;
}
