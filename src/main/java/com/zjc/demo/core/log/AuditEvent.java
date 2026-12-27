package com.zjc.demo.core.log;

import com.zjc.demo.core.audit.AuditAction;
import java.time.LocalDateTime;

/**
 * 操作审计事件：切面在请求线程内组装（含 before/after 快照的脱敏 JSON），
 * 发布后由 SysAuditRecorder 异步落库 sys_audit_log。
 *
 * <p>
 * {@code beforeData / afterData} 是脱敏后的 JSON 字符串（jsonb 直存）：
 * update 只含变更字段对，create 只有 after 全量、before 为 {@code null}，
 * delete 相反，KICK 两者皆 {@code null}。
 *
 * @param traceId      链路 ID，关联 sys_api_log / sys_error_log
 * @param module       业务模块
 * @param action       操作类型
 * @param operation    操作描述
 * @param objectType   操作对象类型
 * @param objectId     操作对象主键
 * @param beforeData   变更前快照 JSON，可为 {@code null}
 * @param afterData    变更后快照 JSON，可为 {@code null}
 * @param success      结果：true 成功 / false 安全类失败（403、429）
 * @param errorMessage 失败原因，成功为 {@code null}
 * @param userId       操作人主键
 * @param username     操作人用户名
 * @param clientIp     操作来源 IP
 * @param userAgent    终端信息
 * @param auditTime    操作发生时间（请求线程时钟，与落库时间解耦）
 * @author jiancai.zhong
 */
public record AuditEvent(
        String traceId,
        String module,
        AuditAction action,
        String operation,
        String objectType,
        String objectId,
        String beforeData,
        String afterData,
        boolean success,
        String errorMessage,
        Long userId,
        String username,
        String clientIp,
        String userAgent,
        LocalDateTime auditTime) {
}
