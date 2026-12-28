package com.zjc.demo.system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.IService;
import com.zjc.demo.core.audit.AuditAction;
import com.zjc.demo.system.entity.SysAuditLog;
import java.time.LocalDateTime;

/**
 * 操作审计日志 Service。写入方是 SysAuditRecorder（异步落库）；
 * 查询口径与 api / error 日志一致（管理端审计页与告警排查共用）。
 *
 * @author jiancai.zhong
 */
public interface SysAuditLogService extends IService<SysAuditLog> {

    /**
     * 分页查询：username 模糊、objectType / action / success 精确、时间范围按 create_time。
     *
     * @param page       分页参数
     * @param username   操作人关键字（模糊）
     * @param objectType 对象类型（精确，如 SysUser / SysMailTemplate）
     * @param action     动作类型（精确）
     * @param success    成功与否（精确，1/0——0 含越权与非法操作）
     * @param beginTime  下界（含）
     * @param endTime    上界（含）
     * @return 分页结果
     */
    Page<SysAuditLog> searchByCondition(Page<SysAuditLog> page, String username, String objectType,
            AuditAction action, Integer success, LocalDateTime beginTime, LocalDateTime endTime);

    /**
     * 单批物理删除保留期之前的审计记录（绕过逻辑删除，日志无软删语义），
     * 分批循环由清理任务统一控制。
     *
     * @param threshold 时间阈值
     * @param batchSize 单批行数
     * @return 本批删除行数
     */
    long deleteBefore(LocalDateTime threshold, int batchSize);
}
