package com.zjc.demo.system.dto;

import com.zjc.demo.system.entity.SysUser;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 用户详情 / 分页的出参——sys_user 对外的白名单视图。
 *
 * <p>
 * 最小必要字段原则：只包含管理页回显需要的业务列。刻意缺失的字段即契约承诺——
 * {@code password}（BCrypt 密文不是前端该看到的）、{@code lastLoginIp}（内部安全数据）、
 * 审计五件套（{@code createBy/updateBy/createTime/updateTime/deleted}，服务端掌管）。
 * 由 {@code SysUserConverter} 从 {@link SysUser} 编译期映射生成，Entity 新增字段
 * 不会自动出现在本视图，新增对外字段必须先改这里（白名单语义）。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
public class SysUserVo implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private Long id;

    private String username;

    private String nickname;

    private String realName;

    private String phone;

    private String email;

    private String avatar;

    /**
     * 性别：0 未知 / 1 男 / 2 女。
     */
    private Integer gender;

    private LocalDate birthday;

    /**
     * 状态：0 禁用 / 1 启用 / 2 锁定。
     */
    private Integer status;

    private Long deptId;

    private String remark;

    /**
     * 最近登录时间。最近登录 IP 属内部安全数据，不对外。
     */
    private LocalDateTime lastLoginTime;
}
