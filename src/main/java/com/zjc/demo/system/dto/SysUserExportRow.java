package com.zjc.demo.system.dto;

import cn.idev.excel.annotation.ExcelProperty;
import java.io.Serial;
import java.io.Serializable;
import lombok.Getter;
import lombok.Setter;

/**
 * 用户 Excel 导出行模型（导出用，列即表头）。
 *
 * <p>
 * 导入用 {@link SysUserImportRow}：两个方向要的列不同（导入不需要审计展示列），
 * 刻意拆成两个类，避免「一个模型两头将就」。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysUserExportRow implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @ExcelProperty("登录名")
    private String username;

    @ExcelProperty("昵称")
    private String nickname;

    @ExcelProperty("真实姓名")
    private String realName;

    @ExcelProperty("手机号")
    private String phone;

    @ExcelProperty("邮箱")
    private String email;

    @ExcelProperty("性别")
    private String gender;

    @ExcelProperty("状态")
    private String status;

    @ExcelProperty("创建时间")
    private String createTime;
}
