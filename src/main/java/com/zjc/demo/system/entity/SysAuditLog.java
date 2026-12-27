package com.zjc.demo.system.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.zjc.demo.common.entity.BaseEntity;
import com.zjc.demo.core.audit.AuditAction;
import com.zjc.demo.core.typehandler.PgJsonbTypeHandler;
import com.baomidou.mybatisplus.annotation.TableField;
import java.io.Serial;
import lombok.Getter;
import lombok.Setter;

/**
 * 操作审计日志：管理操作的 before/after 变更记录（合规审计）。
 *
 * <p>
 * 写入方是 SysAuditRecorder（AuditAspect 发布事件后异步落库）；字段语义与
 * sys_api_log / sys_error_log 对齐（雪花 ID、审计五件套、trace_id 关联）。
 * {@code beforeData / afterData} 是脱敏后的 JSON 串：update 只含变更字段对，
 * create 只有 after 全量、delete 只有 before 全量，KICK 两者皆 NULL。
 *
 * @author jiancai.zhong
 */
@Getter
@Setter
@TableName(value = "sys_audit_log", autoResultMap = true)
public class SysAuditLog extends BaseEntity {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 链路 ID，关联 sys_api_log / sys_error_log。
     */
    private String traceId;

    /**
     * 业务模块名。
     */
    private String module;

    /**
     * 操作类型：CREATE / UPDATE / DELETE / KICK。
     */
    private AuditAction action;

    /**
     * 操作描述。
     */
    private String operation;

    /**
     * 操作对象类型，如 SysUser。
     */
    private String objectType;

    /**
     * 操作对象主键；新增场景来自接口返回的主键。
     */
    private String objectId;

    /**
     * 变更前快照（脱敏后 JSON），可为 NULL。
     */
    @TableField(typeHandler = PgJsonbTypeHandler.class)
    private String beforeData;

    /**
     * 变更后快照（脱敏后 JSON），可为 NULL。
     */
    @TableField(typeHandler = PgJsonbTypeHandler.class)
    private String afterData;

    /**
     * 结果：1 成功 / 0 安全类失败。
     */
    private Integer success;

    /**
     * 失败原因，成功为 NULL。
     */
    private String errorMessage;

    /**
     * 操作人用户名（JWT extra 解析冗余）。
     */
    private String username;

    /**
     * 操作人主键。
     */
    private Long userId;

    /**
     * 操作来源 IP。
     */
    private String clientIp;

    /**
     * 终端信息。
     */
    private String userAgent;
}
