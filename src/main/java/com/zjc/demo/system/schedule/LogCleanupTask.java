package com.zjc.demo.system.schedule;

import com.zjc.demo.system.service.SysApiLogService;
import com.zjc.demo.system.service.SysAuditLogService;
import com.zjc.demo.system.service.SysErrorLogService;
import java.time.LocalDateTime;
import java.util.function.LongSupplier;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 过期日志清理任务：物理删除 sys_api_log / sys_error_log / sys_audit_log 中超过保留期的记录
 * （审计日志保留期独立可配）。
 *
 * <p>
 * 清理走 Mapper 的原生 SQL（DELETE WHERE id IN (SELECT ... LIMIT n)）：
 * MP 的逻辑删除会把 delete 拦截成 UPDATE SET deleted=1，日志没有软删语义——
 * 过期即物理删，软删行同样清理，否则表会随时间无限膨胀。分批循环直到清空，
 * 单批行数由 app.log.cleanup.batch-size 控制，避免大事务长锁表。
 *
 * <p>
 * 调度：默认每天凌晨 2 点（app.log.cleanup.cron 可改）；app.log.cleanup.enabled=false
 * 时不创建本 bean。多实例部署下本任务幂等安全，见 {@link ScheduleConfig} 的说明。
 *
 * @author jiancai.zhong
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "app.log.cleanup", name = "enabled",
        havingValue = "true", matchIfMissing = true)
public class LogCleanupTask {

    private final LogCleanupProperties properties;

    private final SysApiLogService sysApiLogService;

    private final SysErrorLogService sysErrorLogService;

    private final SysAuditLogService sysAuditLogService;

    public LogCleanupTask(LogCleanupProperties properties, SysApiLogService sysApiLogService,
            SysErrorLogService sysErrorLogService, SysAuditLogService sysAuditLogService) {
        this.properties = properties;
        this.sysApiLogService = sysApiLogService;
        this.sysErrorLogService = sysErrorLogService;
        this.sysAuditLogService = sysAuditLogService;
    }

    /**
     * 定时入口：按保留天数清三张日志表（审计表阈值独立可配），批次循环到清空为止。
     */
    @Scheduled(cron = "${app.log.cleanup.cron:0 0 2 * * ?}")
    public void cleanupExpiredLogs() {
        LocalDateTime threshold = LocalDateTime.now().minusDays(properties.getRetentionDays());
        long apiDeleted = drainBatch(() -> sysApiLogService.deleteBefore(threshold, properties.getBatchSize()));
        long errorDeleted = drainBatch(() -> sysErrorLogService.deleteBefore(threshold, properties.getBatchSize()));
        // 审计日志保留期独立可配（合规要求可长于技术日志），阈值分开算
        LocalDateTime auditThreshold = LocalDateTime.now().minusDays(properties.getAuditRetentionDays());
        long auditDeleted = drainBatch(() -> sysAuditLogService.deleteBefore(auditThreshold, properties.getBatchSize()));
        if (apiDeleted > 0 || errorDeleted > 0 || auditDeleted > 0) {
            log.info("过期日志清理完成: threshold={}, sys_api_log={}, sys_error_log={}, auditThreshold={}, sys_audit_log={}",
                    threshold, apiDeleted, errorDeleted, auditThreshold, auditDeleted);
        }
    }

    /**
     * 反复调用单批删除直到删空（返回 0），返回累计删除行数。
     *
     * @param batchDeleter 单批删除操作
     * @return 累计删除行数
     */
    private long drainBatch(LongSupplier batchDeleter) {
        long total = 0;
        long batch;
        while ((batch = batchDeleter.getAsLong()) > 0) {
            total += batch;
        }
        return total;
    }
}
